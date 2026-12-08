package luzzr.muse.ui.screens.audiobook

import luzzr.muse.domain.model.ReadAlongFontFamily
import luzzr.muse.domain.model.ReadAlongTextIndex
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadAlongChapterScriptContractTest {
    @Test
    fun `paged restore uses body viewport and waits for layout`() {
        val script = buildRestoreScrollScript(progress = 0.5f, paged = true)

        assertTrue(script.contains("const scroller = isPaged ? (document.getElementById('muse-viewport')"))
        assertTrue(script.contains("scroller.clientWidth || window.innerWidth"))
        assertTrue(script.contains("scroller.clientHeight || window.innerHeight"))
        assertTrue(script.contains("scroller.scrollWidth - viewport"))
        assertTrue(script.contains("const raw = max * 0.5"))
        assertTrue(script.contains("scroller.scrollLeft = Math.min(max, Math.max(0, page * viewport))"))
        assertTrue(script.contains("requestAnimationFrame(() => requestAnimationFrame"))
        assertFalse(script.contains("const viewport = isPaged ? window.innerWidth"))
        assertFalse(script.contains("scroller.scrollLeft = max * 0.5"))
    }

    @Test
    fun `setup script keeps viewport and mature reader tap zones`() {
        val script = buildSetupScript(
            settings = ReadAlongSettingsState(),
            annotations = emptyList(),
            jumpMode = false
        )

        assertTrue(script.contains("muse-viewport"))
        assertTrue(script.contains("window.__musePaged = paged"))
        assertTrue(script.contains("scrollBy({ left: -width"))
        assertTrue(script.contains("scrollBy({ left: width"))
        assertTrue(script.contains("window.MuseReader.onReaderTap()"))
        assertTrue(script.contains("pager.style.height = `${'$'}{pageHeight}px`"))
        assertTrue(script.contains("viewport.clientWidth || window.innerWidth"))
        assertTrue(script.contains("const pagedWidth = ()"))
        assertTrue(script.contains("::highlight(muse-sentence-active)"))
        assertTrue(script.contains("muse-highlight-overlay"))
        assertTrue(script.contains("window.__museInvalidateHighlightRanges"))
        assertTrue(script.contains("event.preventDefault()"))
        assertTrue(script.contains("scroller.scrollTo({ left: targetPage * width"))
        assertTrue(script.contains("window.__museSuppressNextTap"))
        assertTrue(script.contains("ResizeObserver"))
        assertTrue(script.contains("onPageBoundary"))
        assertTrue(script.contains("rgba(118,87,56,0.16)"))
        assertFalse(script.contains("MuseReaderDiagnostics"))
        // Unconditional annotation cleanup happens even when annotation array is empty
        val cleanupIdx = script.indexOf("document.querySelectorAll('mark[data-muse-anno]').forEach(unwrapMuseNode)")
        val conditionalIdx = script.indexOf("if (annotationData.length)")
        assertTrue(cleanupIdx in 1 until conditionalIdx)
        // Selection listener works in normal reading mode (not locked behind __museJumpMode)
        val selectionListenerIdx = script.indexOf("document.addEventListener('selectionchange'")
        val nextStatement = script.substring(selectionListenerIdx, selectionListenerIdx + 120)
        assertFalse(nextStatement.contains("if (!window.__museJumpMode) return;"))
    }

    @Test
    fun `book font mode preserves embedded EPUB font rules`() {
        val bookScript = buildSetupScript(
            settings = ReadAlongSettingsState(fontFamily = ReadAlongFontFamily.BOOK),
            annotations = emptyList(),
            jumpMode = false
        )
        val serifScript = buildSetupScript(
            settings = ReadAlongSettingsState(fontFamily = ReadAlongFontFamily.SERIF),
            annotations = emptyList(),
            jumpMode = false
        )

        assertFalse(bookScript.contains("font-family:"))
        assertTrue(serifScript.contains("font-family: Georgia"))
    }

    @Test
    fun `highlight index renders active ranges without changing EPUB DOM`() {
        val index = ReadAlongTextIndex(
            chapterHref = "chapter.xhtml",
            plainText = "甲乙",
            elementIdByChar = null,
            sentenceStartByChar = null,
            unitStartByChar = null,
            sentenceRanges = listOf(0..1),
            unitRanges = listOf(0..0, 1..1)
        )

        val script = buildHighlightIndexScript(index)

        assertTrue(script.contains("window.__museHighlightIndex"))
        assertTrue(script.contains("CSS.highlights.set('muse-sentence-active'"))
        assertTrue(script.contains("new Highlight(activeUnitRange)"))
        assertTrue(script.contains("range.getClientRects()"))
        assertTrue(script.contains("const followRange"))
        assertTrue(script.contains("document.getElementById('muse-viewport')"))
        assertTrue(script.contains("scroller.clientWidth || window.innerWidth"))
        assertTrue(script.contains("scroller.scrollLeft = target"))
        assertFalse(script.contains("scroller.scrollTo({ left: target, behavior: 'smooth' })"))
        assertFalse(script.contains("surroundContents"))
        assertFalse(script.contains("extractContents"))
        assertFalse(script.contains("data-muse-transient"))
        assertFalse(script.contains("wrapRange"))
        assertFalse(script.contains("scrollIntoView"))
        assertFalse(script.contains("order.forEach"))
        assertFalse(script.contains("__museUnitSpans"))
        assertFalse(script.contains("span[data-muse-unit]"))
        assertTrue(script.contains("const wasAutoFollow = state.autoFollow"))
        assertTrue(script.contains("if (autoFollow && (!wasAutoFollow || previousSentence !== sentenceIndex))"))
        assertTrue(script.contains("window.__museResumeFollow"))
        assertTrue(script.contains("__museUserScrollCooldownUntil"))
        assertTrue(script.contains("rawOffsets"))
    }

    @Test
    fun `system theme follows app dark mode palette`() {
        val darkScript = buildSetupScript(
            settings = ReadAlongSettingsState(theme = luzzr.muse.domain.model.ReadAlongTheme.SYSTEM),
            annotations = emptyList(),
            jumpMode = false,
            appDarkTheme = true
        )
        val lightScript = buildSetupScript(
            settings = ReadAlongSettingsState(theme = luzzr.muse.domain.model.ReadAlongTheme.SYSTEM),
            annotations = emptyList(),
            jumpMode = false,
            appDarkTheme = false
        )

        assertTrue(darkScript.contains("#191714"))
        assertTrue(darkScript.contains("color-scheme: dark"))
        assertTrue(lightScript.contains("#F5EFE1"))
        assertTrue(lightScript.contains("color-scheme: light"))
    }

    @Test
    fun `active text follow starts only while playback is running`() {
        assertFalse(shouldFollowActiveText(autoFollow = true, isPlaying = false))
        assertFalse(shouldFollowActiveText(autoFollow = false, isPlaying = true))
        assertTrue(shouldFollowActiveText(autoFollow = true, isPlaying = true))
    }

    @Test
    fun `precomputed highlight requests latest indexed unit without DOM traversal`() {
        val index = ReadAlongTextIndex(
            chapterHref = "chapter.xhtml",
            plainText = "甲乙",
            elementIdByChar = null,
            sentenceStartByChar = null,
            unitStartByChar = null,
            sentenceRanges = listOf(0..1),
            unitRanges = listOf(0..0, 1..1)
        )

        val script = buildPrecomputedHighlightScript(index, activeUnitIndex = 1, activeSentenceIndex = 0, autoFollow = true)

        assertTrue(script.contains("__museApplyHighlight"))
        assertTrue(script.contains("unit: 1"))
        assertTrue(script.contains("sentence: 0"))
        assertFalse(script.contains("createTreeWalker"))
    }

    @Test
    fun `text range script scrolls nearest indexed content`() {
        val script = buildScrollToTextRangeScript(start = -4, end = 12)

        assertTrue(script.contains("Math.min(0, joined.length)"))
        assertTrue(script.contains("scrollIntoView"))
        assertTrue(script.contains("inline: 'nearest'"))
    }
}
