package com.yiqiu.subjectivequiz.state

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.yiqiu.subjectivequiz.model.*
import java.util.concurrent.Executors

/**
 * Transactional SQLite (WAL + FTS5) key-value and full-text search store for QuizRepository.
 * Replaces writing large JSON payloads into SharedPreferences XML files on every mutation,
 * while transparently migrating existing v13 SharedPreferences data on first open.
 */
internal class QuizDatabaseStore(
    context: Context,
    private val legacyPrefs: SharedPreferences = context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE),
    private val dbName: String = StorageNames.DATABASE
) {
    private val helper = DbHelper(context.applicationContext ?: context, dbName)
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "quiz-db-io").apply { isDaemon = true }
    }
    private val cacheLock = Any()
    private val cache = linkedMapOf<String, Any>()
    @Volatile
    internal var failNextCommitForTest: Boolean = false

    init {
        if (dbName == StorageNames.DATABASE) activeStore?.drainPendingAsync()
        migrateLegacyPrefsIfNeeded()
        loadCacheFromDb()
        if (dbName == StorageNames.DATABASE) activeStore = this
    }

    fun getString(key: String, default: String? = null): String? = synchronized(cacheLock) {
        (cache[key] as? String) ?: default
    }

    fun getInt(key: String, default: Int = 0): Int = synchronized(cacheLock) {
        (cache[key] as? Int) ?: default
    }

    fun getLong(key: String, default: Long = 0L): Long = synchronized(cacheLock) {
        (cache[key] as? Long) ?: default
    }

    fun getBoolean(key: String, default: Boolean = false): Boolean = synchronized(cacheLock) {
        (cache[key] as? Boolean) ?: default
    }

    /** Returns a merged snapshot of SQLite domain keys + any remaining draft/UI keys in SharedPreferences. */
    fun allValues(): Map<String, Any> {
        val merged = linkedMapOf<String, Any>()
        legacyPrefs.all.forEach { (k, v) -> if (v != null && k !in DOMAIN_KEYS && k != KEY_SQLITE_ACTIVE) merged[k] = v }
        synchronized(cacheLock) { merged.putAll(cache) }
        return merged
    }

    /** Synchronously commits a batch of mutations inside a single SQLite WAL transaction. */
    fun commitSync(
        clearFirst: Boolean = false,
        legacyEdit: ((SharedPreferences.Editor) -> Unit)? = null,
        block: Batch.() -> Unit
    ): Boolean {
        val batch = Batch().apply(block)
        drainPendingAsync()
        val ok = writeBatchToDb(clearFirst, batch, legacyEdit, allowTestFailure = true)
        if (!ok) return false
        applyBatchToCache(clearFirst, batch)
        return true
    }

    /** Applies cache updates immediately and persists the SQLite WAL transaction asynchronously on the IO thread. */
    fun commitAsync(block: Batch.() -> Unit) {
        val batch = Batch().apply(block)
        applyBatchToCache(clearFirst = false, batch = batch)
        ioExecutor.execute {
            runCatching { writeBatchToDb(clearFirst = false, batch = batch) }
        }
    }

    /** Asynchronously refreshes the SQLite FTS5 full-text search index for questions and knowledge entries. */
    fun rebuildSearchIndexAsync(banks: List<QuizBank>, knowledge: List<KnowledgeEntry>) {
        val bankSnap = banks.toList()
        val knowledgeSnap = knowledge.toList()
        ioExecutor.execute {
            runCatching {
                val db = helper.writableDatabase
                if (!ftsAvailable(db)) return@runCatching
                db.beginTransactionNonExclusive()
                try {
                    db.execSQL("DELETE FROM $TABLE_FTS")
                    val stmt = db.compileStatement(
                        "INSERT INTO $TABLE_FTS (entity_id, entity_type, subject_id, title, body) VALUES (?, ?, ?, ?, ?)"
                    )
                    try {
                        for (bank in bankSnap) {
                            val subjectId = bank.subjectId.orEmpty()
                            for (q in bank.questions) {
                                stmt.clearBindings()
                                stmt.bindString(1, q.id)
                                stmt.bindString(2, TYPE_QUESTION)
                                stmt.bindString(3, subjectId)
                                stmt.bindString(4, "${bank.name} #${q.number}")
                                val bodyText = (q.prompt.editBlocks() + q.answer.editBlocks()).joinToString("\n") { b -> b.text }
                                stmt.bindString(5, bodyText)
                                stmt.executeInsert()
                            }
                        }
                        for (entry in knowledgeSnap) {
                            stmt.clearBindings()
                            stmt.bindString(1, entry.id)
                            stmt.bindString(2, TYPE_KNOWLEDGE)
                            stmt.bindString(3, entry.libraryId.orEmpty())
                            stmt.bindString(4, entry.title)
                            val bodyText = if (entry.contentBlocks.isNotEmpty()) entry.contentBlocks.joinToString("\n") { block -> block.text } else entry.markdown
                            stmt.bindString(5, bodyText)
                            stmt.executeInsert()
                        }
                    } finally {
                        stmt.close()
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
    }

    /** Queries the SQLite FTS5 index, returning matching entity IDs (or empty set if FTS5 is unavailable/empty). */
    fun searchFts(query: String, entityType: String? = null, limit: Int = 200): Set<String> {
        val matchExpr = FtsQueryHelper.buildMatchExpression(query) ?: return emptySet()
        return runCatching {
            val db = helper.readableDatabase
            if (!ftsAvailable(db)) return emptySet()
            val sql = if (entityType != null) {
                "SELECT entity_id FROM $TABLE_FTS WHERE $TABLE_FTS MATCH ? AND entity_type = ? LIMIT ?"
            } else {
                "SELECT entity_id FROM $TABLE_FTS WHERE $TABLE_FTS MATCH ? LIMIT ?"
            }
            val args = if (entityType != null) arrayOf(matchExpr, entityType, limit.toString())
            else arrayOf(matchExpr, limit.toString())
            val out = linkedSetOf<String>()
            db.rawQuery(sql, args).use { cursor ->
                while (cursor.moveToNext()) out += cursor.getString(0)
            }
            out
        }.getOrDefault(emptySet())
    }

    fun clearAll() {
        drainPendingAsync()
        runCatching {
            val db = helper.writableDatabase
            db.beginTransactionNonExclusive()
            try {
                db.delete(TABLE_KV, null, null)
                if (ftsAvailable(db)) db.execSQL("DELETE FROM $TABLE_FTS")
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        synchronized(cacheLock) { cache.clear() }
    }

    fun close() {
        if (activeStore === this) activeStore = null
        drainPendingAsync()
        ioExecutor.shutdown()
        helper.close()
    }

    internal fun drainPendingAsync() {
        runCatching { ioExecutor.submit {}.get() }
    }

    private fun writeBatchToDb(
        clearFirst: Boolean,
        batch: Batch,
        legacyEdit: ((SharedPreferences.Editor) -> Unit)? = null,
        allowTestFailure: Boolean = false
    ): Boolean {
        return runCatching {
            val db = helper.writableDatabase
            db.beginTransactionNonExclusive()
            try {
                if (clearFirst) db.delete(TABLE_KV, null, null)
                batch.removals.forEach { key ->
                    db.delete(TABLE_KV, "k = ?", arrayOf(key))
                }
                batch.puts.forEach { (key, value) ->
                    val cv = ContentValues(3)
                    cv.put("k", key)
                    when (value) {
                        is String -> { cv.put("t", "S"); cv.put("v", value) }
                        is Int -> { cv.put("t", "I"); cv.put("v", value.toString()) }
                        is Long -> { cv.put("t", "L"); cv.put("v", value.toString()) }
                        is Boolean -> { cv.put("t", "B"); cv.put("v", if (value) "1" else "0") }
                        else -> return@forEach
                    }
                    db.insertWithOnConflict(TABLE_KV, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
                }
                if (allowTestFailure && failNextCommitForTest) {
                    failNextCommitForTest = false
                    return false
                }
                if (legacyEdit != null) {
                    val editor = legacyPrefs.edit()
                    legacyEdit(editor)
                    if (!editor.commit()) return false
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            true
        }.getOrDefault(false)
    }

    private fun applyBatchToCache(clearFirst: Boolean, batch: Batch) {
        synchronized(cacheLock) {
            if (clearFirst) cache.clear()
            batch.removals.forEach { cache.remove(it) }
            batch.puts.forEach { (k, v) -> cache[k] = v }
        }
    }

    private fun loadCacheFromDb() {
        val loaded = linkedMapOf<String, Any>()
        runCatching {
            helper.readableDatabase.rawQuery("SELECT k, t, v FROM $TABLE_KV", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val key = cursor.getString(0)
                    val type = cursor.getString(1)
                    val raw = cursor.getString(2)
                    val parsed: Any? = when (type) {
                        "S" -> raw
                        "I" -> raw.toIntOrNull()
                        "L" -> raw.toLongOrNull()
                        "B" -> raw == "1"
                        else -> null
                    }
                    if (parsed != null) loaded[key] = parsed
                }
            }
        }
        synchronized(cacheLock) {
            cache.clear()
            cache.putAll(loaded)
        }
    }

    /** Migrates legacy SharedPreferences domain keys into SQLite once without losing user data. */
    private fun migrateLegacyPrefsIfNeeded() {
        val hasSentinel = legacyPrefs.getBoolean(KEY_SQLITE_ACTIVE, false)
        val dbEmpty = runCatching {
            helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_KV", null).use { c ->
                c.moveToFirst() && c.getInt(0) == 0
            }
        }.getOrDefault(false)
        if (!hasSentinel && !dbEmpty) {
            // Legacy SharedPreferences was explicitly cleared (e.g. instrumentation test reset); reset SQLite to match.
            clearAll()
        }
        val isNowEmpty = if (!hasSentinel && !dbEmpty) true else dbEmpty
        if (!isNowEmpty) return
        val legacyAll = legacyPrefs.all
        val toMigrate = legacyAll.filterKeys { it in DOMAIN_KEYS }
        if (toMigrate.isEmpty()) {
            if (!hasSentinel) legacyPrefs.edit().putBoolean(KEY_SQLITE_ACTIVE, true).commit()
            return
        }
        val batch = Batch()
        toMigrate.forEach { (k, v) ->
            when (v) {
                is String -> batch.putString(k, v)
                is Int -> batch.putInt(k, v)
                is Long -> batch.putLong(k, v)
                is Boolean -> batch.putBoolean(k, v)
            }
        }
        if (writeBatchToDb(clearFirst = false, batch = batch)) {
            val edit = legacyPrefs.edit().putBoolean(KEY_SQLITE_ACTIVE, true)
            toMigrate.keys.forEach { edit.remove(it) }
            edit.commit()
        }
    }

    private fun ftsAvailable(db: SQLiteDatabase): Boolean = runCatching {
        db.rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name=?", arrayOf(TABLE_FTS)).use {
            it.moveToFirst()
        }
    }.getOrDefault(false)

    class Batch {
        internal val puts = linkedMapOf<String, Any>()
        internal val removals = linkedSetOf<String>()

        fun putString(key: String, value: String?): Batch {
            if (value == null) remove(key) else { removals.remove(key); puts[key] = value }
            return this
        }

        fun putInt(key: String, value: Int): Batch {
            removals.remove(key); puts[key] = value
            return this
        }

        fun putLong(key: String, value: Long): Batch {
            removals.remove(key); puts[key] = value
            return this
        }

        fun putBoolean(key: String, value: Boolean): Batch {
            removals.remove(key); puts[key] = value
            return this
        }

        fun remove(key: String): Batch {
            puts.remove(key); removals += key
            return this
        }
    }

    private class DbHelper(context: Context, name: String) : SQLiteOpenHelper(context, name, null, DB_VERSION) {
        init {
            setWriteAheadLoggingEnabled(true)
        }

        override fun onConfigure(db: SQLiteDatabase) {
            super.onConfigure(db)
            db.enableWriteAheadLogging()
            runCatching { db.execSQL("PRAGMA synchronous = NORMAL") }
            runCatching { db.execSQL("PRAGMA temp_store = MEMORY") }
        }

        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE_KV (k TEXT PRIMARY KEY NOT NULL, t TEXT NOT NULL, v TEXT NOT NULL)")
            runCatching {
                db.execSQL(
                    "CREATE VIRTUAL TABLE IF NOT EXISTS $TABLE_FTS USING fts5(" +
                        "entity_id UNINDEXED, entity_type UNINDEXED, subject_id UNINDEXED, title, body, tokenize='unicode61')"
                )
            }
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            onCreate(db)
        }
    }

    companion object {
        private const val DB_VERSION = 1
        private const val TABLE_KV = "kv_store"
        private const val TABLE_FTS = "search_index"
        internal const val KEY_SQLITE_ACTIVE = "_sqlite_v13_active"
        const val TYPE_QUESTION = "question"
        const val TYPE_KNOWLEDGE = "knowledge"

        @Volatile
        private var activeStore: QuizDatabaseStore? = null

        /**
         * Reads a domain String key from the active SQLite cache (or SQLite file when no repository
         * instance is alive yet), falling back to legacy SharedPreferences before migration.
         */
        fun readDomainString(context: Context, key: String, default: String? = null): String? {
            val legacyPrefs = context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE)
            if (legacyPrefs.getBoolean(KEY_SQLITE_ACTIVE, false)) {
                activeStore?.let { return it.getString(key, default) }
                val dbFile = context.getDatabasePath(StorageNames.DATABASE)
                if (dbFile.isFile) {
                    val fromDb = runCatching {
                        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                            db.rawQuery("SELECT v FROM $TABLE_KV WHERE k = ? AND t = 'S'", arrayOf(key)).use { c ->
                                if (c.moveToFirst()) c.getString(0) else null
                            }
                        }
                    }.getOrNull()
                    if (fromDb != null) return fromDb
                }
            }
            return legacyPrefs.getString(key, default)
        }

        /**
         * Returns a merged map of SQLite domain keys and legacy SharedPreferences draft keys.
         */
        fun readAllValues(context: Context): Map<String, Any> {
            val legacyPrefs = context.getSharedPreferences(StorageNames.PREFS, Context.MODE_PRIVATE)
            if (legacyPrefs.getBoolean(KEY_SQLITE_ACTIVE, false)) {
                activeStore?.let { return it.allValues() }
                val merged = linkedMapOf<String, Any>()
                legacyPrefs.all.forEach { (k, v) -> if (v != null && k !in DOMAIN_KEYS && k != KEY_SQLITE_ACTIVE) merged[k] = v }
                val dbFile = context.getDatabasePath(StorageNames.DATABASE)
                if (dbFile.isFile) {
                    runCatching {
                        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                            db.rawQuery("SELECT k, t, v FROM $TABLE_KV", null).use { c ->
                                while (c.moveToNext()) {
                                    val k = c.getString(0); val t = c.getString(1); val raw = c.getString(2)
                                    val parsed: Any? = when (t) {
                                        "S" -> raw; "I" -> raw.toIntOrNull(); "L" -> raw.toLongOrNull(); "B" -> raw == "1"; else -> null
                                    }
                                    if (parsed != null) merged[k] = parsed
                                }
                            }
                        }
                    }
                }
                return merged
            }
            return legacyPrefs.all.mapNotNull { (k, v) -> if (v != null) k to v else null }.toMap()
        }

        /** Keys owned by SQLite rather than SharedPreferences (drafts remain in SharedPreferences). */
        val DOMAIN_KEYS = setOf(
            "schema_version",
            "basic_subjects",
            "composite_subjects",
            "banks",
            "question_notes",
            "knowledge_entries",
            "knowledge_chapters",
            "knowledge_sections",
            "knowledge_favorites",
            "knowledge_redirects",
            "knowledge_name_changes180",
            "knowledge_review",
            "favorite_questions",
            "wrong_book",
            "activities",
            "practice_session",
            "knowledge_practice_session",
            "linked_practices",
            "linked_practice_parents",
            "active_bank_id",
            "profile_name",
            "profile_avatar",
            "profile_background",
            "theme_seed_color",
            "eye_comfort",
            "ai_preferences",
            "update_preferences"
        )
    }
}

/** Pure helper for building safe SQLite FTS5 MATCH queries (unit-testable on JVM). */
internal object FtsQueryHelper {
    fun buildMatchExpression(rawQuery: String): String? {
        val tokens = rawQuery.trim()
            .split(Regex("\\s+"))
            .map { it.replace("\"", "").replace("*", "").trim() }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" AND ") { "\"$it\"*" }
    }
}

/**
 * Hybrid storage adapter routing all heavy domain keys to SQLite WAL ([QuizDatabaseStore])
 * while keeping transient editor/note draft keys interoperable with [SharedPreferences].
 * Atomic commit() and background apply() semantics are preserved across both stores.
 */
internal class QuizStorageAdapter(
    val dbStore: QuizDatabaseStore,
    private val legacyPrefs: SharedPreferences
) : SharedPreferences {

    private fun isDomainKey(key: String?): Boolean = key != null && key in QuizDatabaseStore.DOMAIN_KEYS

    override fun getAll(): MutableMap<String, *> = dbStore.allValues().toMutableMap()

    override fun getString(key: String?, defValue: String?): String? =
        if (isDomainKey(key)) dbStore.getString(key!!, defValue) else legacyPrefs.getString(key, defValue)

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        legacyPrefs.getStringSet(key, defValues)

    override fun getInt(key: String?, defValue: Int): Int =
        if (isDomainKey(key)) dbStore.getInt(key!!, defValue) else legacyPrefs.getInt(key, defValue)

    override fun getLong(key: String?, defValue: Long): Long =
        if (isDomainKey(key)) dbStore.getLong(key!!, defValue) else legacyPrefs.getLong(key, defValue)

    override fun getFloat(key: String?, defValue: Float): Float =
        legacyPrefs.getFloat(key, defValue)

    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        if (isDomainKey(key)) dbStore.getBoolean(key!!, defValue) else legacyPrefs.getBoolean(key, defValue)

    override fun contains(key: String?): Boolean =
        if (isDomainKey(key)) dbStore.allValues().containsKey(key) else legacyPrefs.contains(key)

    override fun edit(): SharedPreferences.Editor = HybridEditor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        legacyPrefs.registerOnSharedPreferenceChangeListener(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
        legacyPrefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    private inner class HybridEditor : SharedPreferences.Editor {
        private var clearAll = false
        private val domainOps = mutableListOf<(QuizDatabaseStore.Batch) -> Unit>()
        private val legacyOps = mutableListOf<(SharedPreferences.Editor) -> Unit>()

        override fun putString(key: String?, value: String?): SharedPreferences.Editor {
            if (isDomainKey(key)) domainOps += { it.putString(key!!, value) }
            else legacyOps += { it.putString(key, value) }
            return this
        }

        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor {
            legacyOps += { it.putStringSet(key, values) }
            return this
        }

        override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
            if (isDomainKey(key)) domainOps += { it.putInt(key!!, value) }
            else legacyOps += { it.putInt(key, value) }
            return this
        }

        override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
            if (isDomainKey(key)) domainOps += { it.putLong(key!!, value) }
            else legacyOps += { it.putLong(key, value) }
            return this
        }

        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor {
            legacyOps += { it.putFloat(key, value) }
            return this
        }

        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
            if (isDomainKey(key)) domainOps += { it.putBoolean(key!!, value) }
            else legacyOps += { it.putBoolean(key, value) }
            return this
        }

        override fun remove(key: String?): SharedPreferences.Editor {
            if (isDomainKey(key)) domainOps += { it.remove(key!!) }
            else legacyOps += { it.remove(key) }
            return this
        }

        override fun clear(): SharedPreferences.Editor {
            clearAll = true
            domainOps.clear()
            legacyOps.clear()
            return this
        }

        override fun commit(): Boolean {
            val legacyEdit: ((SharedPreferences.Editor) -> Unit)? = if (clearAll || legacyOps.isNotEmpty()) {
                { editor ->
                    if (clearAll) editor.clear().putBoolean(QuizDatabaseStore.KEY_SQLITE_ACTIVE, true)
                    legacyOps.forEach { it(editor) }
                }
            } else null
            return if (clearAll || domainOps.isNotEmpty()) {
                dbStore.commitSync(clearFirst = clearAll, legacyEdit = legacyEdit) {
                    domainOps.forEach { it(this) }
                }
            } else if (legacyEdit != null) {
                val editor = legacyPrefs.edit()
                legacyEdit(editor)
                editor.commit()
            } else {
                true
            }
        }

        override fun apply() {
            if (clearAll) {
                dbStore.clearAll()
                val editor = legacyPrefs.edit().clear()
                legacyOps.forEach { it(editor) }
                editor.apply()
                return
            }
            if (domainOps.isNotEmpty()) {
                dbStore.commitAsync { domainOps.forEach { it(this) } }
            }
            if (legacyOps.isNotEmpty()) {
                val editor = legacyPrefs.edit()
                legacyOps.forEach { it(editor) }
                editor.apply()
            }
        }
    }
}
