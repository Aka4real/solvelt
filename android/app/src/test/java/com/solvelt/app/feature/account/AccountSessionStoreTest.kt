package com.solvelt.app.feature.account

import com.solvelt.app.core.network.FiatCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSessionStoreTest {

    @Test
    fun `persists and reloads authenticated user and merchant profiles cleanly`() {
        val backend = InMemoryAccountPersistence()
        val store = AccountSessionStore(persistence = backend)

        val user = UserProfile(
            id = "usr-123",
            email = "ada@kopako.ng",
            walletAddress = "Ho5vmods3ZvjAegHJ8mZTnDa1zbp2Rw4HDNy8Ni2bjfU",
            authProvider = "both",
            hasPassword = true,
            accountRole = AccountRole.BOTH,
            fullName = "Ada Okafor",
            displayHandle = "@adatech",
            phone = "+2348012345678",
            country = "Nigeria",
            preferredCurrency = FiatCurrency.NGN,
            onboardingCompleted = true,
        )
        val merchant = MerchantProfile(
            userId = "usr-123",
            businessName = "Kopa Cafe & Roasters",
            businessCategory = "Cafe & Restaurant",
            businessAddress = "14 Admiralty Way, Lekki Phase 1",
            businessEmail = "billing@kopako.ng",
            businessPhone = "+2348099988877",
            taxId = "RC-994411",
            taxRateBps = 750,
            taxLabel = "VAT",
            invoicePrefix = "KOPA",
            defaultCurrency = FiatCurrency.NGN,
            receivingWallet = "kopacafe.skr",
            receiptFooter = "Freshly roasted in Lagos!",
            logoBase64 = "data:image/jpeg;base64,AAAA",
            isRegistered = true,
        )

        store.saveAuthenticated(
            token = "tok_live_abc",
            expiresAt = "2027-01-01T00:00:00Z",
            user = user,
            merchant = merchant,
        )

        val reloaded = AccountSessionStore(persistence = backend).loadSnapshot()
        assertNotNull(reloaded)
        assertEquals(AccountSessionStore.MODE_AUTHENTICATED, reloaded?.mode)
        assertEquals("tok_live_abc", reloaded?.token)
        assertEquals("2027-01-01T00:00:00Z", reloaded?.expiresAt)
        assertEquals(user, reloaded?.user)
        assertEquals(merchant, reloaded?.merchant)

        store.clear()
        assertNull(AccountSessionStore(persistence = backend).loadSnapshot())
    }

    @Test
    fun `persists and reloads guest sandbox session with empty token`() {
        val backend = InMemoryAccountPersistence()
        val store = AccountSessionStore(persistence = backend)

        val guestUser = UserProfile(
            id = "guest",
            authProvider = "guest",
            accountRole = AccountRole.BOTH,
            fullName = "Emulator Judge",
            country = "United States",
            preferredCurrency = FiatCurrency.USD,
            onboardingCompleted = true,
        )
        val guestMerchant = MerchantProfile(
            businessName = "Judge Demo Store",
            taxRateBps = 500,
            taxLabel = "Sales Tax",
            invoicePrefix = "JD",
            defaultCurrency = FiatCurrency.USD,
            isRegistered = true,
        )

        store.saveGuest(guestUser, guestMerchant)

        val restored = store.loadSnapshot()
        assertNotNull(restored)
        assertEquals(AccountSessionStore.MODE_GUEST, restored?.mode)
        assertTrue(restored?.token.isNullOrEmpty())
        assertEquals(guestUser, restored?.user)
        assertEquals(guestMerchant, restored?.merchant)
    }

    @Test
    fun `merchant snapshot requires registration and business name and clamps tax bps`() {
        val unregistered = MerchantProfile(businessName = "Hidden Biz", isRegistered = false)
        assertNull(unregistered.toInvoiceSnapshot())

        val blankName = MerchantProfile(businessName = "   ", isRegistered = true)
        assertNull(blankName.toInvoiceSnapshot())

        val registered = MerchantProfile(
            businessName = "  Kopa Studio  ",
            businessCategory = "  Design ",
            businessAddress = " Lagos ",
            businessEmail = " hi@kopa.studio ",
            businessPhone = " +234000 ",
            taxId = " VAT-123 ",
            taxRateBps = 9999,
            taxLabel = "",
            receiptFooter = " Thanks! ",
            logoBase64 = "data:image/jpeg;base64,BBB",
            isRegistered = true,
        )
        val snapshot = registered.toInvoiceSnapshot()
        assertNotNull(snapshot)
        assertEquals("Kopa Studio", snapshot?.businessName)
        assertEquals("Design", snapshot?.businessCategory)
        assertEquals("Lagos", snapshot?.businessAddress)
        assertEquals("hi@kopa.studio", snapshot?.businessEmail)
        assertEquals("+234000", snapshot?.businessPhone)
        assertEquals("VAT-123", snapshot?.taxId)
        assertEquals(5000, snapshot?.taxRateBps)
        assertEquals("VAT", snapshot?.taxLabel)
        assertEquals("Thanks!", snapshot?.receiptFooter)
        assertEquals("data:image/jpeg;base64,BBB", snapshot?.logoBase64)
    }

    @Test
    fun `merchant prefix validation and tax formatting behave deterministically`() {
        assertEquals("SV", MerchantProfile(invoicePrefix = "kpa!").effectiveInvoicePrefix)
        assertEquals("SV", MerchantProfile(invoicePrefix = "1").effectiveInvoicePrefix)
        assertEquals("SV", MerchantProfile(invoicePrefix = "1234567").effectiveInvoicePrefix)
        assertEquals("ABC12", MerchantProfile(invoicePrefix = " abc12 ").effectiveInvoicePrefix)

        assertEquals("0%", MerchantProfile.formatTaxBps(0))
        assertEquals("0%", MerchantProfile.formatTaxBps(-50))
        assertEquals("7.5%", MerchantProfile.formatTaxBps(750))
        assertEquals("15%", MerchantProfile.formatTaxBps(1500))
        assertEquals("7.25%", MerchantProfile.formatTaxBps(725))
        assertEquals("50%", MerchantProfile.formatTaxBps(9999))
    }
}
