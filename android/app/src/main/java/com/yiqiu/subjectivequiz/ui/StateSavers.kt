package com.yiqiu.subjectivequiz.ui

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import android.net.Uri
import com.yiqiu.subjectivequiz.model.*
import com.yiqiu.subjectivequiz.state.QuestionJsonCodec
import org.json.JSONObject
import com.yiqiu.subjectivequiz.image.NormalizedPoint

internal val UriListSaver = listSaver<List<Uri>, String>(save = { it.map(Uri::toString) }, restore = { it.map(Uri::parse) })
internal val CornersSaver = listSaver<List<NormalizedPoint>, Float>(save = { it.flatMap { p -> listOf(p.x, p.y) } }, restore = { it.chunked(2).map { p -> NormalizedPoint(p[0], p[1]) } })
internal val ReplaceTargetSaver = Saver<Pair<String, Int>?, String>(
    save = { it?.let { target -> JSONObject().put("id", target.first).put("index", target.second).toString() } ?: "" },
    restore = { if (it.isBlank()) null else JSONObject(it).let { target -> target.getString("id") to target.getInt("index") } }
)

internal val QuestionSaver = Saver<Question?, String>(
    save = { it?.let(QuestionJsonCodec::questionToJson)?.toString() ?: "" },
    restore = { if (it.isBlank()) null else QuestionJsonCodec.parseQuestion(JSONObject(it)) }
)

internal val ImagesSaver = Saver<List<QuestionImage>, String>(
    save = { QuestionJsonCodec.contentToJson(QuestionContent.Images(it)).toString() },
    restore = { (QuestionJsonCodec.parseContent(JSONObject(it)) as QuestionContent.Images).images }
)

internal val NoteSaver = Saver<QuestionNote, String>(
    save = { com.yiqiu.subjectivequiz.state.DraftNoteCodec.encode(it) },
    restore = { com.yiqiu.subjectivequiz.state.DraftNoteCodec.decode(it)!! }
)

internal val QuestionRefSaver = Saver<QuestionRef?, String>(
    save = { ref -> ref?.let { JSONObject().put("bankId", it.bankId).put("bankName", it.bankName)
        .put("question", QuestionJsonCodec.questionToJson(it.question)).toString() } ?: "" },
    restore = { text -> if (text.isBlank()) null else JSONObject(text).let {
        QuestionRef(it.getString("bankId"), it.getString("bankName"), QuestionJsonCodec.parseQuestion(it.getJSONObject("question")))
    } }
)

// listSaver treats an empty list as "do not save". Keep a header so an explicit
// empty selection is restored instead of falling back to all available banks.
internal val BankSelectionSaver = listSaver<Set<String>, String>(save = { listOf("bank-selection") + it }, restore = { it.drop(1).toSet() })

internal val MarkdownSectionsSaver = Saver<List<MarkdownSection>, String>(
    save = { QuestionJsonCodec.contentToJson(QuestionContent.Markdown(it)).toString() },
    restore = { (QuestionJsonCodec.parseContent(JSONObject(it)) as QuestionContent.Markdown).blocks }
)

internal val QuestionBlocksSaver = Saver<List<KnowledgeContentBlock>,String>(save={QuestionJsonCodec.contentToJson(QuestionContent.Blocks(it)).toString()},restore={(QuestionJsonCodec.parseContent(JSONObject(it)) as QuestionContent.Blocks).blocks})
