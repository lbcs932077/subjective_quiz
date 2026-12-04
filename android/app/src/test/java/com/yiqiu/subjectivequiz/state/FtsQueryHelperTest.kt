package com.yiqiu.subjectivequiz.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FtsQueryHelperTest {
    @Test fun blankQueryReturnsNull() {
        assertNull(FtsQueryHelper.buildMatchExpression(""))
        assertNull(FtsQueryHelper.buildMatchExpression("   \"*\"  "))
    }

    @Test fun multiTermQueryBuildsPrefixAndExpression() {
        assertEquals("\"微积分\"* AND \"泰勒公式\"*", FtsQueryHelper.buildMatchExpression("  微积分   泰勒公式 "))
    }

    @Test fun stripsQuotesAndWildcardsSafely() {
        assertEquals("\"limit\"* AND \"x->0\"*", FtsQueryHelper.buildMatchExpression("\"limit\"* x->0"))
    }
}
