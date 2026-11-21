package app.finman.autofill

import app.finman.data.PasswordEntry
import org.junit.Assert.*
import org.junit.Test

class DomainMatchTest {
    private fun login(url: String = "https://bank.example.com") = PasswordEntry(title = "Bank", username = "synthetic", password = "test-only", url = url)
    @Test fun exactCanonicalHostMatches() {
        assertTrue(matchesDomain(login(), "BANK.EXAMPLE.COM."))
        assertTrue(matchesDomain(login("https://bank.example.com:443/login"), "bank.example.com"))
    }
    @Test fun titleParentSuffixAndSiblingNeverMatch() {
        listOf("bank.evil.com", "example.com", "evilbank.example.com", "login.bank.example.com", "bank.example.com.evil.com").forEach {
            assertFalse(it, matchesDomain(login(), it))
        }
        assertFalse(matchesDomain(login(""), "bank.com"))
        assertFalse(matchesDomain(login("https://com"), "bank.com"))
    }
    @Test fun malformedOrUserInfoUrlsFailClosed() {
        listOf("https://bank.example.com@evil.com", "javascript:bank.example.com", "not a host", "https:///bank.example.com").forEach {
            assertFalse(it, matchesDomain(login(it), "bank.example.com"))
        }
    }
}
