package com.sindhueggcentre.henaura.pwa

import org.junit.Assert.assertEquals
import org.junit.Test

class PwaConfigTest {

    @Test
    fun baseUrl_isAmazonIndia() {
        assertEquals("https://www.amazon.in/", PwaConfig.BASE_URL)
    }

    @Test
    fun classifyUrl_keepsAmazonAndHttpsInWebView() {
        assertEquals(
            NavigationAction.LoadInWebView,
            PwaConfig.classifyUrl("https://www.amazon.in/dp/B09G9BL5CP"),
        )
        assertEquals(
            NavigationAction.LoadInWebView,
            PwaConfig.classifyUrl("https://amazon.in/gp/cart/view.html"),
        )
        assertEquals(
            NavigationAction.LoadInWebView,
            PwaConfig.classifyUrl("https://secure-bank-3ds.example.com/auth"),
        )
    }

    @Test
    fun classifyUrl_routesExternalSchemesAndPlayStoreOutOfWebView() {
        assertEquals(
            NavigationAction.OpenExternalApp("upi://pay?pa=amazon@apl"),
            PwaConfig.classifyUrl("upi://pay?pa=amazon@apl"),
        )
        assertEquals(
            NavigationAction.OpenExternalApp("tel:+91180030009009"),
            PwaConfig.classifyUrl("tel:+91180030009009"),
        )
        assertEquals(
            NavigationAction.OpenExternalApp("https://play.google.com/store/apps/details?id=in.amazon.mShop.android.shopping"),
            PwaConfig.classifyUrl("https://play.google.com/store/apps/details?id=in.amazon.mShop.android.shopping"),
        )
        assertEquals(
            NavigationAction.HandleIntentUri("intent://pay#Intent;scheme=upi;end"),
            PwaConfig.classifyUrl("intent://pay#Intent;scheme=upi;end"),
        )
    }

    @Test
    fun classifyUrl_blocksLocalAndBlankUrls() {
        assertEquals(NavigationAction.Block, PwaConfig.classifyUrl(null))
        assertEquals(NavigationAction.Block, PwaConfig.classifyUrl("   "))
        assertEquals(NavigationAction.Block, PwaConfig.classifyUrl("file:///etc/passwd"))
        assertEquals(NavigationAction.Block, PwaConfig.classifyUrl("javascript:alert(1)"))
    }

    @Test
    fun resolveInitialUrl_acceptsAmazonIndiaAndFallsBackToBaseUrl() {
        assertEquals(
            "https://www.amazon.in/dp/B09G9BL5CP",
            PwaConfig.resolveInitialUrl("https://www.amazon.in/dp/B09G9BL5CP"),
        )
        assertEquals(
            "https://amazon.in/deals",
            PwaConfig.resolveInitialUrl("http://amazon.in/deals"),
        )
        assertEquals(
            PwaConfig.BASE_URL,
            PwaConfig.resolveInitialUrl("https://evil.example.com/phish"),
        )
        assertEquals(
            PwaConfig.BASE_URL,
            PwaConfig.resolveInitialUrl(null),
        )
    }
}
