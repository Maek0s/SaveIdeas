package com.maek0s.saveideas.supabase

import java.security.SecureRandom
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString

/** The secret that proves that the device that asks for a session is the one that opened the browser. */
internal fun newVerifier(): String = ByteArray(32).also(SecureRandom()::nextBytes).toByteString().base64Url().trimEnd('=')

/** What the browser may see of [verifier]. */
internal fun challengeOf(verifier: String): String = verifier.encodeUtf8().sha256().base64Url().trimEnd('=')
