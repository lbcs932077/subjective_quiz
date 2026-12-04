package com.yiqiu.subjectivequiz.model
import org.junit.Test
import org.junit.Assert.*
class KnowledgePrerequisitesTest {
    private fun entry(id:String, refs:List<String> = emptyList(),lib:String="math") = KnowledgeEntry(id=id,title=id,markdown="body",libraryId=lib,prerequisiteIds=refs)
    @Test fun graphSupportsSharedPrerequisitesAndRejectsCycles() {
        val graph=listOf(entry("a",listOf("b","c")),entry("b",listOf("d")),entry("c",listOf("d")),entry("d"))
        KnowledgePrerequisites.validate(graph)
        assertFalse(KnowledgePrerequisites.canLink(graph,"d","math",emptyList(),"a"))
        assertTrue(KnowledgePrerequisites.canLink(graph,"b","math",listOf("d"),"c"))
        assertTrue(runCatching { KnowledgePrerequisites.validate(graph.map { if(it.id=="d") it.copy(prerequisiteIds=listOf("a")) else it }) }.isFailure)
    }
    @Test fun rejectsMissingCrossSubjectDuplicateAndSelfLinks() {
        listOf(listOf("missing"),listOf("a"),listOf("b","b"),listOf("other")).forEach { refs ->
            assertTrue(runCatching { KnowledgePrerequisites.validate(listOf(entry("a",refs),entry("b"),entry("other",lib="physics"))) }.isFailure)
        }
    }
    @Test fun orderedRelationsRoundTripAndLegacyDefaultsToEmpty() {
        val graph=listOf(entry("a",listOf("c","b")),entry("b"),entry("c"))
        assertEquals(graph,KnowledgeCodec.decode(KnowledgeCodec.encode(graph)))
        val legacy=org.json.JSONArray(KnowledgeCodec.encode(listOf(entry("a"))))
        legacy.getJSONObject(0).remove("prerequisiteIds")
        assertTrue(KnowledgeCodec.decode(legacy.toString()).single().prerequisiteIds.isEmpty())
    }
}
