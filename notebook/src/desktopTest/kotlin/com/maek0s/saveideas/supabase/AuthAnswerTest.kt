package com.maek0s.saveideas.supabase

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

class AuthAnswerTest {
    @Test
    fun readsTheCode() {
        listOf("code=code-secret", "state=a&code=code-secret", "code=code-secret&other").forEach { query ->
            val answer = assertIs<AuthAnswer.Code>(authAnswerIn(query), query)

            assertEquals("code-secret", answer.value)
            assertFalse("secret" in answer.toString())
        }
    }

    @Test
    fun readsARefusal() {
        assertEquals(AuthAnswer.Refused, authAnswerIn("error=access_denied&error_description=No+quiero"))
    }

    @Test
    fun anythingElseIsNotAnAnswer() {
        listOf(
            "",
            "code",
            "code=",
            "error=",
            "Code=code-secret",
            "code=one&code=two",
            "code=code-secret&error=access_denied",
            "code=a%20b",
            "code=a b",
            "code=ñ",
            "code=<b>",
            "code=" + "a".repeat(513),
        ).forEach { assertNull(authAnswerIn(it), it.take(40)) }
    }
}
