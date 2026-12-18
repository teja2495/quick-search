package com.tk.quicksearch.searchEngines

import com.tk.quicksearch.search.core.CustomSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CustomEngineBrowserTest {
    private val web = "https://example.com/?q={{query}}"
    private val appLink = "someapp://search?q={{query}}"

    private fun resolve(
        template: String,
        browser: String?,
        hasDefault: Boolean = true,
        installed: Boolean = true,
    ) = resolveCustomEngineBrowser(template, browser, { hasDefault }, { installed })

    @Test
    fun availableSelectionIsKept() {
        assertNull(resolve(web, null))
        assertEquals("org.browser", resolve(web, "org.browser", hasDefault = false))
        assertEquals(IN_APP_BROWSER_PACKAGE, resolve(web, IN_APP_BROWSER_PACKAGE, hasDefault = false, installed = false))
    }

    @Test
    fun missingBrowserFallsBackToInApp() {
        assertEquals(IN_APP_BROWSER_PACKAGE, resolve(web, "org.browser", installed = false))
        assertEquals(IN_APP_BROWSER_PACKAGE, resolve(web, null, hasDefault = false))
        assertEquals(IN_APP_BROWSER_PACKAGE, resolve("example.com?u=https://a.b/{{query}}", null, hasDefault = false))
    }

    @Test
    fun appLinksKeepTheirSelection() {
        assertNull(resolve(appLink, null, hasDefault = false))
        assertEquals("org.browser", resolve(appLink, "org.browser", installed = false))
    }

    @Test
    fun longPressSwapsInAppAndDefaultBrowser() {
        assertEquals(CustomEngineOpen.InBrowser(null), longPress(web, IN_APP_BROWSER_PACKAGE))
        assertEquals(CustomEngineOpen.InBrowser(IN_APP_BROWSER_PACKAGE), longPress(web, null))
        assertEquals(CustomEngineOpen.InBrowser(IN_APP_BROWSER_PACKAGE), longPress(web, "org.browser"))
    }

    @Test
    fun longPressThatRepeatsTheTapDoesNothing() {
        assertEquals(CustomEngineOpen.Nothing, longPress(web, IN_APP_BROWSER_PACKAGE, hasDefault = false))
        assertEquals(CustomEngineOpen.Nothing, longPress(appLink, null))
        assertEquals(CustomEngineOpen.Nothing, longPress(appLink, "org.browser"))
    }

    @Test
    fun longPressDoesNothingAfterBrowserReset() {
        assertEquals(CustomEngineOpen.Nothing, longPress(web, "org.browser", installed = false))
        assertEquals(CustomEngineOpen.Nothing, longPress(web, null, hasDefault = false))
        assertEquals(CustomEngineOpen.Nothing, longPress(web, IN_APP_BROWSER_PACKAGE, reset = true))
    }

    private fun longPress(
        template: String,
        browser: String?,
        hasDefault: Boolean = true,
        installed: Boolean = true,
        reset: Boolean = false,
    ) = customEngineLongPress(
        CustomSearchEngine("id", "Name", template, browserPackage = browser, browserReset = reset),
        resolve(template, browser, hasDefault, installed),
    ) { hasDefault }
}
