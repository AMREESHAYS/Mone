package com.example.mone

import org.junit.Assert.assertTrue
import org.junit.Test

class HumanizeTest {
    private fun msg(raw: String, loggedIn: Boolean = false) = Downloader.humanize(raw, loggedIn)

    @Test fun httpErrorsAreNotReportedAsNetworkErrors() {
        assertTrue(msg("ERROR: [generic] Unable to download webpage: HTTP Error 404: Not Found").startsWith("This post isn't available"))
        assertTrue(msg("ERROR: [generic] Unable to download webpage: HTTP Error 429: Too Many Requests").contains("rate-limiting"))
        assertTrue(msg("ERROR: [generic] Unable to download webpage: HTTP Error 403: Forbidden").contains("rate-limiting"))
    }

    @Test fun realNetworkErrors() {
        assertTrue(msg("Unable to download webpage: <urlopen error [Errno 7] No address associated with hostname>").startsWith("Network error"))
    }

    @Test fun instagramLoginDependsOnSession() {
        val raw = "ERROR: [Instagram] abc: Instagram sent an empty media response. Use --cookies"
        assertTrue(msg(raw, loggedIn = false).contains("Tap “Log in to Instagram”"))
        assertTrue(msg(raw, loggedIn = true).contains("expired"))
    }

    @Test fun impersonationBlock() {
        assertTrue(msg("ERROR: [dailymotion] x7tgad0: The extractor is attempting impersonation, but none of these impersonate targets are available: firefox.").contains("blocks Mone"))
    }

    @Test fun unknownErrorIsTrimmedNotDumped() {
        val m = msg("ERROR: something odd happened\nTraceback (most recent call last):\n  File x")
        assertTrue(m, m == "Couldn't download this link:\nsomething odd happened")
    }
}
