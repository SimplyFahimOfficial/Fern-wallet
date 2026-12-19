package com.fernwallet.data.backup.auto

import io.kotest.matchers.shouldBe
import org.junit.Test

class CredentialWrapperTest {
    private val key = FakeVault.newKey()
    private val wrapper = CredentialWrapper { key }
    private val password = "pässwörd-日本語-🔑 with spaces".toCharArray()

    @Test
    fun `a password round trips, also with non-ASCII characters`() {
        String(wrapper.unwrap(wrapper.wrap(password))!!) shouldBe String(password)
    }

    @Test
    fun `the wrapped text holds neither the password nor anything readable, and differs every time`() {
        val a = wrapper.wrap(password)
        val b = wrapper.wrap(password)

        a shouldBe a.trim()
        a.contains("pässwörd") shouldBe false
        (a != b) shouldBe true // a fresh IV each time
        a.startsWith("v1:") shouldBe true
    }

    @Test
    fun `another key, a changed byte, a cut value or someone else's text unwraps to nothing`() {
        val wrapped = wrapper.wrap(password)

        CredentialWrapper { FakeVault.newKey() }.unwrap(wrapped) shouldBe null // the Keystore key is gone or replaced
        CredentialWrapper { null }.unwrap(wrapped) shouldBe null
        val bytes = java.util.Base64.getDecoder().decode(wrapped.removePrefix("v1:"))
        for (i in bytes.indices) {
            val tampered = "v1:" + java.util.Base64.getEncoder().encodeToString(
                bytes.copyOf().also {
                    it[i] = (it[i].toInt() xor 1).toByte()
                }
            )
            wrapper.unwrap(tampered) shouldBe null
        }
        wrapper.unwrap("v1:" + java.util.Base64.getEncoder().encodeToString(bytes.copyOf(8))) shouldBe null
        wrapper.unwrap("v1:%%%") shouldBe null
        wrapper.unwrap("v2:AAAA") shouldBe null
        wrapper.unwrap("") shouldBe null
    }

    @Test
    fun `without a key nothing can be wrapped`() {
        io.kotest.assertions.throwables.shouldThrow<IllegalStateException> { CredentialWrapper { null }.wrap(password) }
    }
}
