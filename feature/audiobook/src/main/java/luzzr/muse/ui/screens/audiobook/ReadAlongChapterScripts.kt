package luzzr.muse.ui.screens.audiobook

import luzzr.muse.domain.model.ReadAlongAnnotation
import luzzr.muse.domain.model.ReadAlongFontFamily
import luzzr.muse.domain.model.ReadAlongFontWeight
import luzzr.muse.domain.model.ReadAlongPagerMode
import luzzr.muse.domain.model.ReadAlongTextIndex
import luzzr.muse.domain.model.ReadAlongTheme
import org.json.JSONArray
import org.json.JSONObject

internal fun buildScrollToFragmentScript(fragment: String, reduceMotion: Boolean = false): String {
    val quotedId = JSONObject.quote(fragment)
    val scrollBehavior = if (reduceMotion) "auto" else "smooth"
    return """
        (() => {
          const targetId = $quotedId;
          const el = document.getElementById(targetId)
            || (window.CSS && CSS.escape ? document.querySelector('[name="' + CSS.escape(targetId) + '"]') : null);
          if (el && el.scrollIntoView) {
            el.scrollIntoView({ behavior: '$scrollBehavior', block: 'start', inline: 'nearest' });
          }
        })();
    """.trimIndent()
}

internal fun buildScrollToTextRangeScript(start: Int, end: Int, reduceMotion: Boolean = false): String {
    val safeStart = start.coerceAtLeast(0)
    val safeEnd = end.coerceAtLeast(safeStart + 1)
    val scrollBehavior = if (reduceMotion) "auto" else "smooth"
    return """
        (() => {
          const root = document.body;
          if (!root) return;
          const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
          const nodes = [];
          let joined = '';
          let prevSpace = false;
          let node;
          while ((node = walker.nextNode())) {
            const parent = node.parentElement;
            if (parent && (parent.closest('script,style') || parent.closest('[aria-hidden="true"]') || parent.closest('[data-muse-skip]'))) continue;
            const raw = node.nodeValue || '';
            const rawOffsets = [];
            let i = 0;
            while (i < raw.length) {
              const ch = raw[i];
              if (/[\s\u00a0\u2002\u2003\u2009]/.test(ch)) {
                if (!prevSpace) {
                  rawOffsets.push(i);
                  prevSpace = true;
                }
                while (i + 1 < raw.length && /[\s\u00a0\u2002\u2003\u2009]/.test(raw[i + 1])) i++;
              } else {
                rawOffsets.push(i);
                prevSpace = false;
              }
              i++;
            }
            rawOffsets.push(raw.length);
            const collapsedLength = rawOffsets.length - 1;
            nodes.push({ node, start: joined.length, collapsedLength, rawOffsets });
            joined += ' '.repeat(collapsedLength);
          }
          if (!nodes.length) return;
          const from = Math.min($safeStart, joined.length);
          const to = Math.min(Math.max($safeEnd, from + 1), joined.length);
          if (to <= from) return;
          const point = (offset, preferEnd) => {
            for (let i = 0; i < nodes.length; i += 1) {
              const item = nodes[i];
              const boundary = item.start + item.collapsedLength;
              if (offset < boundary || (preferEnd && offset === boundary)) {
                const local = Math.max(0, Math.min(item.collapsedLength, offset - item.start));
                return [item.node, item.rawOffsets[local]];
              }
            }
            const last = nodes[nodes.length - 1];
            return [last.node, (last.node.nodeValue || '').length];
          };
          const startPoint = point(from, false);
          const endPoint = point(to, true);
          const range = document.createRange();
          range.setStart(startPoint[0], startPoint[1]);
          range.setEnd(endPoint[0], endPoint[1]);
          const parent = range.startContainer.parentElement;
          const target = parent && parent.closest
            ? (parent.closest('span[data-muse-unit], mark.muse-sentence') || parent)
            : parent;
          if (target && target.scrollIntoView) {
            target.scrollIntoView({ behavior: '$scrollBehavior', block: 'center', inline: 'nearest' });
          }
        })();
    """.trimIndent()
}

internal fun buildRestoreScrollScript(progress: Float, paged: Boolean): String {
    val safe = progress.coerceIn(0f, 1f)
    return """
        (() => {
          const apply = () => {
            const isPaged = document.body.classList.contains('muse-paged');
            const scroller = isPaged ? (document.getElementById('muse-viewport') || document.documentElement) : (document.scrollingElement || document.documentElement);
            const viewport = isPaged
              ? Math.max(1, scroller.clientWidth || window.innerWidth)
              : Math.max(1, scroller.clientHeight || window.innerHeight);
            const max = isPaged
              ? Math.max(0, scroller.scrollWidth - viewport)
              : Math.max(0, scroller.scrollHeight - viewport);
            if (isPaged) {
              const raw = max * $safe;
              const page = Math.round(raw / viewport);
              scroller.scrollLeft = Math.min(max, Math.max(0, page * viewport));
            } else {
              scroller.scrollTop = max * $safe;
            }
          };
          requestAnimationFrame(() => requestAnimationFrame(() => {
            if (document.fonts && document.fonts.ready) document.fonts.ready.then(apply, apply);
            else apply();
          }));
        })();
    """.trimIndent()
}

internal fun buildSetupScript(
    settings: ReadAlongSettingsState,
    annotations: List<ReadAlongAnnotation>,
    jumpMode: Boolean,
    reduceMotion: Boolean = false,
    appDarkTheme: Boolean = false
): String {
    val resolvedTheme = settings.theme.resolve(appDarkTheme)
    val palette = when (resolvedTheme) {
        ReadAlongTheme.PAPER, ReadAlongTheme.SYSTEM ->
            "#F5EFE1|#35281F|#D1C4B4|#765738|rgba(118,87,56,0.16)|rgba(118,87,56,0.34)"
        ReadAlongTheme.SEPIA ->
            "#F1E6D0|#4B4033|#D9C5A4|#9B6E42|rgba(155,110,66,0.20)|rgba(155,110,66,0.38)"
        ReadAlongTheme.NIGHT ->
            "#191714|#F3ECE4|#4E463D|#C6A078|rgba(198,160,120,0.18)|rgba(198,160,120,0.38)"
    }.split('|')
    val fontFamily = when (settings.fontFamily) {
        ReadAlongFontFamily.BOOK -> null
        ReadAlongFontFamily.SERIF -> "Georgia, 'Noto Serif CJK SC', 'Source Han Serif SC', serif"
        ReadAlongFontFamily.SANS -> "'Noto Sans CJK SC', 'Source Han Sans SC', system-ui, sans-serif"
        ReadAlongFontFamily.MONO -> "'JetBrains Mono', 'Source Code Pro', monospace"
        ReadAlongFontFamily.SYSTEM -> "system-ui, -apple-system, sans-serif"
    }
    val fontFamilyRule = fontFamily?.let { "font-family: $it;" }.orEmpty()
    val fontWeight = when (settings.fontWeight) {
        ReadAlongFontWeight.REGULAR -> 400
        ReadAlongFontWeight.MEDIUM -> 500
        ReadAlongFontWeight.SEMIBOLD -> 600
    }
    val annotationJson = annotationsToJson(annotations)
    val scrollBehavior = if (reduceMotion) "auto" else "smooth"
    return """
        (() => {
          const root = document.documentElement;
          const old = document.getElementById('muse-readalong-style');
          if (old) old.remove();
          const style = document.createElement('style');
          style.id = 'muse-readalong-style';
          style.textContent = `
${buildReaderCss(settings, resolvedTheme, palette, fontFamilyRule, fontWeight, reduceMotion)}
          `;
          document.head.appendChild(style);
          const paged = ${settings.pagerMode == ReadAlongPagerMode.PAGED};
          let viewport = document.getElementById('muse-viewport');
          let pager = document.getElementById('muse-pager');
          if (paged && !pager) {
            viewport = document.createElement('div');
            viewport.id = 'muse-viewport';
            pager = document.createElement('div');
            pager.id = 'muse-pager';
            while (document.body.firstChild) pager.appendChild(document.body.firstChild);
            viewport.appendChild(pager);
            document.body.appendChild(viewport);
          } else if (paged && pager && !viewport) {
            viewport = document.createElement('div');
            viewport.id = 'muse-viewport';
            pager.replaceWith(viewport);
            viewport.appendChild(pager);
          } else if (!paged && pager) {
            while (pager.firstChild) document.body.appendChild(pager.firstChild);
            pager.remove();
            viewport?.remove();
            pager = null;
            viewport = null;
          }
          document.body.classList.toggle('muse-paged', paged);
          document.documentElement.classList.toggle('muse-paged-root', paged);
          const layoutPagedColumns = () => {
            const viewport = document.getElementById('muse-viewport');
            const pager = document.getElementById('muse-pager');
            if (!document.body.classList.contains('muse-paged') || !viewport || !pager) return;
            const pageWidth = Math.max(1, viewport.clientWidth || window.innerWidth);
            const pageHeight = Math.max(1, viewport.clientHeight || window.innerHeight);
            viewport.style.display = 'block';
            viewport.style.width = `${'$'}{pageWidth}px`;
            viewport.style.minWidth = `${'$'}{pageWidth}px`;
            viewport.style.height = `${'$'}{pageHeight}px`;
            viewport.style.minHeight = `${'$'}{pageHeight}px`;
            viewport.style.overflowX = 'auto';
            viewport.style.overflowY = 'hidden';
            pager.style.display = 'block';
            pager.style.width = `${'$'}{pageWidth}px`;
            pager.style.minWidth = `${'$'}{pageWidth}px`;
            pager.style.height = `${'$'}{pageHeight}px`;
            pager.style.minHeight = `${'$'}{pageHeight}px`;
            pager.style.columnWidth = `${'$'}{Math.max(1, pageWidth - 48)}px`;
            pager.style.columnGap = '48px';
            pager.style.columnFill = 'auto';
          };
          layoutPagedColumns();
          if (typeof ResizeObserver === 'function' && !window.__musePagedResizeObserver) {
            const observer = new ResizeObserver(() => {
              layoutPagedColumns();
              if (window.__museInvalidateHighlightRanges) window.__museInvalidateHighlightRanges();
            });
            observer.observe(document.documentElement);
            window.__musePagedResizeObserver = observer;
          }
          const collectCollapsedNodes = (container) => {
            const walker = document.createTreeWalker(container, NodeFilter.SHOW_TEXT);
            const nodes = [];
            let joinedLen = 0;
            let prevSpace = false;
            let node;
            while ((node = walker.nextNode())) {
              const parent = node.parentElement;
              if (parent && (parent.closest('script,style') || parent.closest('[aria-hidden="true"]') || parent.closest('[data-muse-skip]'))) continue;
              const raw = node.nodeValue || '';
              const rawOffsets = [];
              let i = 0;
              while (i < raw.length) {
                const ch = raw[i];
                if (/[\s\u00a0\u2002\u2003\u2009]/.test(ch)) {
                  if (!prevSpace) {
                    rawOffsets.push(i);
                    prevSpace = true;
                  }
                  while (i + 1 < raw.length && /[\s\u00a0\u2002\u2003\u2009]/.test(raw[i + 1])) i++;
                } else {
                  rawOffsets.push(i);
                  prevSpace = false;
                }
                i++;
              }
              rawOffsets.push(raw.length);
              const collapsedLength = rawOffsets.length - 1;
              nodes.push({ node, start: joinedLen, collapsedLength, rawOffsets });
              joinedLen += collapsedLength;
            }
            return { nodes, totalLength: joinedLen };
          };
          const collapsedPointAt = (nodes, offset, preferEnd) => {
            for (let i = 0; i < nodes.length; i += 1) {
              const item = nodes[i];
              const boundary = item.start + item.collapsedLength;
              if (offset < boundary || (preferEnd && offset === boundary)) {
                const local = Math.max(0, Math.min(item.collapsedLength, offset - item.start));
                return [item.node, item.rawOffsets[local]];
              }
            }
            const last = nodes[nodes.length - 1];
            return last ? [last.node, (last.node.nodeValue || '').length] : null;
          };
          window.__museJumpMode = $jumpMode;
          window.__musePaged = paged;
          window.__museReduceMotion = $reduceMotion;
          if (!window.__museReadAlongClickInstalled) {
${buildReaderInteractionScript(scrollBehavior)}
          }
          const scrollHandler = window.__museReadAlongScrollHandler;
          const oldScrollTarget = window.__museReadAlongScrollTarget;
          if (oldScrollTarget && oldScrollTarget !== viewport && scrollHandler) {
            oldScrollTarget.removeEventListener('scroll', scrollHandler);
          }
          if (paged && viewport && scrollHandler && oldScrollTarget !== viewport) {
            viewport.addEventListener('scroll', scrollHandler, {passive: true});
            window.__museReadAlongScrollTarget = viewport;
          } else if (!paged) {
            window.__museReadAlongScrollTarget = null;
          }
          const unwrapMuseNode = (node) => {
            const parent = node && node.parentNode;
            if (!parent) return;
            while (node.firstChild) parent.insertBefore(node.firstChild, node);
            parent.removeChild(node);
            parent.normalize();
          };
          document.querySelectorAll('mark[data-muse-anno]').forEach(unwrapMuseNode);
          const annotationData = $annotationJson;
          if (annotationData.length) {
            annotationData.forEach((range) => {
              applyAnnotation(range);
            });
          }
          function applyAnnotation(range) {
            const { start, end, color, href, elementId } = range;
            const target = document.body;
            if (!target) return;
            const { nodes, totalLength } = collectCollapsedNodes(target);
            const from = Math.max(0, Math.min(start, totalLength));
            const to = Math.max(from + 1, Math.min(end, totalLength));
            if (to <= from) return;
            const startPoint = collapsedPointAt(nodes, from, false);
            const endPoint = collapsedPointAt(nodes, to, true);
            if (!startPoint || !endPoint) return;
            const range_ = document.createRange();
            range_.setStart(startPoint[0], startPoint[1]);
            range_.setEnd(endPoint[0], endPoint[1]);
            const mark = document.createElement('mark');
            mark.className = 'muse-anno-' + color;
            mark.dataset.museAnno = 'true';
            mark.dataset.museHref = href || '';
            mark.dataset.museElement = elementId || '';
            mark.dataset.museCharStart = String(start);
            mark.dataset.museCharEnd = String(end);
            try {
              range_.surroundContents(mark);
            } catch (_) {
              const f = range_.extractContents();
              mark.appendChild(f);
              range_.insertNode(mark);
            }
          }
          if (window.__museInvalidateHighlightRanges) window.__museInvalidateHighlightRanges();
        })();
    """.trimIndent()
}

private fun buildReaderCss(
    settings: ReadAlongSettingsState,
    resolvedTheme: ReadAlongTheme,
    palette: List<String>,
    fontFamilyRule: String,
    fontWeight: Int,
    reduceMotion: Boolean
): String {
    val isNight = resolvedTheme == ReadAlongTheme.NIGHT
    val transitionRule = if (reduceMotion) {
        ""
    } else {
        "transition: background-color 260ms ease, color 260ms ease, font-size 180ms ease, line-height 180ms ease;"
    }
    val nightOverrides = if (isNight) {
        """
        body, p, div, span, li, blockquote, section, article { color: ${palette[1]} !important; background-color: transparent !important; }
        img { filter: brightness(0.88) contrast(1.04); ${if (reduceMotion) "" else "transition: filter 260ms ease;"} }
        """.trimIndent()
    } else {
        ""
    }
    return """
    :root { color-scheme: ${if (isNight) "dark" else "light"}; }
    html, body { margin: 0; padding: 0; min-height: 100%; background: ${palette[0]}; color: ${palette[1]};
      $transitionRule
      overflow-x: hidden;
      overflow-y: ${if (settings.pagerMode == ReadAlongPagerMode.PAGED) "hidden" else "auto"}; }
    html.muse-paged-root { overflow: hidden; }
    body { $fontFamilyRule
      font-size: ${settings.fontScale}em; line-height: ${settings.lineHeightScale};
      font-weight: $fontWeight; letter-spacing: 0.01em;
      padding: 72px 24px 128px; max-width: 760px; margin: 0 auto;
      word-break: break-word; text-rendering: optimizeLegibility;
      -webkit-font-smoothing: antialiased; }
    body.muse-paged { height: 100vh; min-height: 100vh; width: 100%; min-width: 100%; max-width: none; box-sizing: border-box;
      margin: 0; padding: 0; overflow: visible; white-space: normal; }
    body.muse-paged #muse-viewport { width: 100%; min-width: 100%; height: 100vh; min-height: 100vh; box-sizing: border-box;
      overflow-x: auto; overflow-y: hidden; }
    body.muse-paged #muse-pager { width: 100%; min-width: 100%; height: 100vh; min-height: 100vh; box-sizing: border-box;
      padding: 72px 24px 128px; column-width: calc(100% - 48px); column-gap: 48px;
      column-fill: auto; overflow: visible; }
    p { margin: 0 0 ${settings.paragraphSpacing}em; text-align: justify; }
    h1, h2, h3, h4 { color: ${palette[1]}; line-height: 1.35; margin: 1.4em 0 .7em; }
    img { max-width: 100%; height: auto; border-radius: 14px; }
    $nightOverrides
    a { color: ${palette[3]} !important; }
    ::highlight(muse-sentence-active) { background-color: ${palette[4]}; color: inherit; }
    ::highlight(muse-unit-active) { background-color: ${palette[5]}; color: inherit; }
    #muse-highlight-overlay { position: fixed; inset: 0; overflow: hidden; pointer-events: none; z-index: 2147483647; }
    #muse-highlight-overlay .muse-sentence-rect { position: absolute; background: ${palette[4]}; border-radius: 6px; ${if (reduceMotion) "" else "transition: opacity 160ms ease;"} }
    #muse-highlight-overlay .muse-unit-rect { position: absolute; background: ${palette[5]}; border-radius: 6px; ${if (reduceMotion) "" else "transition: opacity 120ms ease;"} }
    [data-muse] { cursor: pointer; }
    mark.muse-anno-yellow { background: rgba(255, 213, 79, ${if (isNight) "0.28" else "0.40"}) !important; border-radius: 3px; padding: 0 2px; -webkit-box-decoration-break: clone; box-decoration-break: clone; }
    mark.muse-anno-green { background: rgba(129, 199, 132, ${if (isNight) "0.28" else "0.40"}) !important; border-radius: 3px; padding: 0 2px; -webkit-box-decoration-break: clone; box-decoration-break: clone; }
    mark.muse-anno-pink { background: rgba(244, 143, 177, ${if (isNight) "0.28" else "0.40"}) !important; border-radius: 3px; padding: 0 2px; -webkit-box-decoration-break: clone; box-decoration-break: clone; }
    mark.muse-anno-blue { background: rgba(100, 181, 246, ${if (isNight) "0.28" else "0.40"}) !important; border-radius: 3px; padding: 0 2px; -webkit-box-decoration-break: clone; box-decoration-break: clone; }
    mark.muse-anno-underline { background: transparent !important; border-bottom: 2px solid ${palette[3]}; border-radius: 0; padding: 0; }
    ::selection { background: ${palette[2]}; }
    """.trimIndent().prependIndent("            ")
}

private fun buildReaderInteractionScript(scrollBehavior: String): String = """
    const pagedWidth = () => Math.max(
      1,
      document.getElementById('muse-viewport')?.clientWidth || window.innerWidth
    );
    document.addEventListener('click', (event) => {
      if (window.__museSuppressNextTap && Date.now() < window.__museSuppressNextTap) return;
      const sel = window.getSelection();
      if (sel && !sel.isCollapsed && String(sel).trim().length > 0) return;
      const target = event.target && event.target.closest
        ? event.target.closest('[data-muse]')
        : null;
      if (window.__museJumpMode) {
        if (!target || !window.MuseReader) return;
        const href = target.dataset.museHref || '';
        const elementId = target.dataset.museElement || '';
        const position = Number(target.dataset.museStart || '0');
        window.MuseReader.seekToSentence(href, elementId, position);
        return;
      }
      if (!window.MuseReader) return;
      const width = pagedWidth();
      if (window.__musePaged && event.clientX < width * 0.28) {
        const scroller = document.getElementById('muse-viewport');
        if (scroller) {
          if (scroller.scrollLeft <= 2 && window.MuseReader.onPageBoundary) {
            window.MuseReader.onPageBoundary(-1);
          } else {
            scroller.scrollBy({ left: -width, behavior: '$scrollBehavior' });
          }
        }
        return;
      }
      if (window.__musePaged && event.clientX > width * 0.72) {
        const scroller = document.getElementById('muse-viewport');
        if (scroller) {
          if (scroller.scrollLeft + width >= scroller.scrollWidth - 2 && window.MuseReader.onPageBoundary) {
            window.MuseReader.onPageBoundary(1);
          } else {
            scroller.scrollBy({ left: width, behavior: '$scrollBehavior' });
          }
        }
        return;
      }
      window.MuseReader.onReaderTap();
    }, {passive: true});
    const selectionOffset = (targetNode, targetOffset) => {
      if (!document.body || !targetNode) return -1;
      const { nodes } = collectCollapsedNodes(document.body);
      if (targetNode.nodeType === 3) {
        const item = nodes.find((entry) => entry.node === targetNode);
        if (item) {
          let local = 0;
          while (local < item.collapsedLength && item.rawOffsets[local] < targetOffset) local++;
          return item.start + local;
        }
      }
      const range = document.createRange();
      range.setStart(document.body, 0);
      try { range.setEnd(targetNode, targetOffset); } catch (_) { return -1; }
      let offset = 0;
      for (const item of nodes) {
        const len = (item.node.nodeValue || '').length;
        if (len === 0) continue;
        const nr = document.createRange();
        nr.selectNodeContents(item.node);
        if (range.compareBoundaryPoints(Range.END_TO_END, nr) >= 0) {
          offset = item.start + item.collapsedLength;
        } else if (range.compareBoundaryPoints(Range.END_TO_START, nr) < 0) {
          offset = item.start;
          break;
        }
      }
      return offset;
    };
    const selectionState = { start: -1, end: -1, at: 0 };
    let selectionDebounceTimer = null;
    const notifySelection = (start, end, immediate) => {
      if (end <= start || !window.MuseReader) return;
      const emit = () => {
        const now = Date.now();
        if (selectionState.start === start && selectionState.end === end && now - selectionState.at < 800) return;
        selectionState.start = start;
        selectionState.end = end;
        selectionState.at = now;
        window.MuseReader.onSelection(start, end);
      };
      if (selectionDebounceTimer) clearTimeout(selectionDebounceTimer);
      if (immediate) {
        emit();
      } else {
        selectionDebounceTimer = setTimeout(emit, 280);
      }
    };
    document.addEventListener('selectionchange', () => {
      const sel = window.getSelection();
      if (!sel || sel.rangeCount === 0 || sel.isCollapsed) return;
      const range = sel.getRangeAt(0);
      const a = selectionOffset(range.startContainer, range.startOffset);
      const b = selectionOffset(range.endContainer, range.endOffset);
      if (a < 0 || b < 0) return;
      const from = Math.min(a, b);
      const to = Math.max(a, b);
      if (to > from) notifySelection(from, to, false);
    });
    let longPressTimer = null;
    let longPressPoint = null;
    let swipeStart = null;
    const clearLongPress = () => {
      if (longPressTimer) clearTimeout(longPressTimer);
      longPressTimer = null;
      longPressPoint = null;
    };
    document.addEventListener('touchstart', (event) => {
      if (event.touches.length !== 1) return;
      const point = event.touches[0];
      const scroller = window.__musePaged ? document.getElementById('muse-viewport') : null;
      swipeStart = { x: point.clientX, y: point.clientY, scrollLeft: scroller ? scroller.scrollLeft : 0 };
      if (!window.__museJumpMode) return;
      longPressPoint = { x: point.clientX, y: point.clientY };
      clearTimeout(longPressTimer);
      longPressTimer = setTimeout(() => {
        if (!longPressPoint) return;
        let caretRange = null;
        if (document.caretRangeFromPoint) {
          caretRange = document.caretRangeFromPoint(longPressPoint.x, longPressPoint.y);
        } else if (document.caretPositionFromPoint) {
          const caret = document.caretPositionFromPoint(longPressPoint.x, longPressPoint.y);
          if (caret) {
            caretRange = document.createRange();
            caretRange.setStart(caret.offsetNode, caret.offset);
            caretRange.collapse(true);
          }
        }
        if (!caretRange) return;
        const offset = selectionOffset(caretRange.startContainer, caretRange.startOffset);
        if (offset >= 0) notifySelection(offset, offset + 1, true);
      }, 550);
    }, {passive: true});
    document.addEventListener('touchmove', (event) => {
      if (event.touches.length !== 1) return;
      const point = event.touches[0];
      if (longPressPoint && Math.hypot(point.clientX - longPressPoint.x, point.clientY - longPressPoint.y) > 18) clearLongPress();
      if (!swipeStart) return;
      const dx = point.clientX - swipeStart.x;
      const dy = point.clientY - swipeStart.y;
      if (!window.__musePaged) {
        if (Math.abs(dy) > 10) {
          window.__museUserScrollCooldownUntil = Date.now() + 4500;
          if (window.MuseReader && window.MuseReader.onUserScrollAway) {
            window.MuseReader.onUserScrollAway(true);
          }
        }
        return;
      }
      if (Math.abs(dx) > 12 && Math.abs(dx) > Math.abs(dy)) event.preventDefault();
    }, {passive: false});
    document.addEventListener('touchend', (event) => {
      const start = swipeStart;
      swipeStart = null;
      clearLongPress();
      if (!start || !window.__musePaged || !event.changedTouches || event.changedTouches.length !== 1) return;
      const point = event.changedTouches[0];
      const dx = point.clientX - start.x;
      const dy = point.clientY - start.y;
      if (Math.abs(dx) < 48 || Math.abs(dx) <= Math.abs(dy)) return;
      const scroller = document.getElementById('muse-viewport');
      if (!scroller) return;
      const width = pagedWidth();
      const page = Math.round(start.scrollLeft / width);
      const maxPage = Math.max(0, Math.round((scroller.scrollWidth - width) / width));
      if (dx > 0 && page <= 0 && window.MuseReader?.onPageBoundary) {
        window.MuseReader.onPageBoundary(-1);
        window.__museSuppressNextTap = Date.now() + 450;
        return;
      }
      if (dx < 0 && page >= maxPage && window.MuseReader?.onPageBoundary) {
        window.MuseReader.onPageBoundary(1);
        window.__museSuppressNextTap = Date.now() + 450;
        return;
      }
      const targetPage = Math.max(0, Math.min(maxPage, page + (dx < 0 ? 1 : -1)));
      scroller.scrollTo({ left: targetPage * width, behavior: '$scrollBehavior' });
      window.__museSuppressNextTap = Date.now() + 450;
    }, {passive: true});
    document.addEventListener('touchcancel', () => { swipeStart = null; clearLongPress(); }, {passive: true});
    let scrollTimer = null;
    let snapTimer = null;
    const handleReaderScroll = () => {
      if (window.__museRefreshHighlightOverlay) window.__museRefreshHighlightOverlay();
      if (scrollTimer) clearTimeout(scrollTimer);
      if (snapTimer) clearTimeout(snapTimer);
      scrollTimer = setTimeout(() => {
        const paged = document.body.classList.contains('muse-paged');
        const scroller = paged ? (document.getElementById('muse-viewport') || document.documentElement) : (document.scrollingElement || document.documentElement);
        const viewport = paged
          ? pagedWidth()
          : Math.max(1, scroller.clientHeight || window.innerHeight);
        const max = paged
          ? Math.max(0, scroller.scrollWidth - viewport)
          : Math.max(0, scroller.scrollHeight - viewport);
        const current = paged ? scroller.scrollLeft : scroller.scrollTop;
        const progress = max > 0 ? Math.min(1, Math.max(0, current / max)) : 0;
        if (window.MuseReader) {
          if (paged) window.MuseReader.onPageProgress(progress);
          else window.MuseReader.onScrollProgress(progress);
        }
        if (paged && max > 0 && viewport > 0) {
          const pageSize = viewport;
          const target = Math.min(max, Math.max(0, Math.round(current / pageSize) * pageSize));
          if (Math.abs(target - current) > 2) {
            snapTimer = setTimeout(() => scroller.scrollTo({ left: target, behavior: '$scrollBehavior' }), 80);
          }
        }
      }, 120);
    };
    window.addEventListener('scroll', handleReaderScroll, {passive: true});
    window.__museReadAlongScrollHandler = handleReaderScroll;
    window.__museReadAlongClickInstalled = true;
""".trimIndent().prependIndent("            ")

internal fun buildHighlightIndexScript(textIndex: ReadAlongTextIndex): String {
    val unitRangesJson = JSONArray().apply {
        textIndex.unitRanges.forEach { range ->
            if (range.isEmpty()) {
                put(JSONArray().put(-1).put(-1))
            } else {
                put(JSONArray().put(range.first).put(range.last + 1))
            }
        }
    }
    val sentenceRangesJson = JSONArray().apply {
        textIndex.sentenceRanges.forEach { range ->
            if (range.isEmpty()) {
                put(JSONArray().put(-1).put(-1))
            } else {
                put(JSONArray().put(range.first).put(range.last + 1))
            }
        }
    }
    return """
        (() => {
          if (!document.body || window.__museHighlightIndex) return;
          const unitRanges = $unitRangesJson;
          const sentenceRanges = $sentenceRangesJson;
          const root = document.body;
          let textNodes = null;
          let activeSentenceRange = null;
          let activeUnitRange = null;
          let overlay = null;
          const state = { unit: -1, sentence: -1, autoFollow: false };
          const supportsCustomHighlights = () => Boolean(
            window.CSS && CSS.highlights && typeof CSS.highlights.set === 'function' && typeof window.Highlight === 'function'
          );
          const collectTextNodes = () => {
            const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
            const nodes = [];
            let joinedLen = 0;
            let prevSpace = false;
            let node;
            while ((node = walker.nextNode())) {
              const parent = node.parentElement;
              if (parent && (parent.closest('script,style') || parent.closest('[aria-hidden="true"]') || parent.closest('[data-muse-skip]'))) continue;
              const raw = node.nodeValue || '';
              const rawOffsets = [];
              let i = 0;
              while (i < raw.length) {
                const ch = raw[i];
                if (/[\s\u00a0\u2002\u2003\u2009]/.test(ch)) {
                  if (!prevSpace) {
                    rawOffsets.push(i);
                    prevSpace = true;
                  }
                  while (i + 1 < raw.length && /[\s\u00a0\u2002\u2003\u2009]/.test(raw[i + 1])) i++;
                } else {
                  rawOffsets.push(i);
                  prevSpace = false;
                }
                i++;
              }
              rawOffsets.push(raw.length);
              const collapsedLength = rawOffsets.length - 1;
              nodes.push({ node, start: joinedLen, collapsedLength, rawOffsets });
              joinedLen += collapsedLength;
            }
            return nodes;
          };
          const pointAt = (nodes, offset, preferEnd) => {
            for (const item of nodes) {
              const boundary = item.start + item.collapsedLength;
              if (offset < boundary || (preferEnd && offset === boundary)) {
                const local = Math.max(0, Math.min(item.collapsedLength, offset - item.start));
                return [item.node, item.rawOffsets[local]];
              }
            }
            const last = nodes[nodes.length - 1];
            return last ? [last.node, (last.node.nodeValue || '').length] : null;
          };
          const rangeFor = (spec) => {
            if (!spec || spec[0] < 0 || spec[1] <= spec[0]) return null;
            textNodes = textNodes || collectTextNodes();
            const start = pointAt(textNodes, spec[0], false);
            const end = pointAt(textNodes, spec[1], true);
            if (!start || !end) return null;
            const range = document.createRange();
            range.setStart(start[0], start[1]);
            range.setEnd(end[0], end[1]);
            return range;
          };
          const clearCssHighlights = () => {
            if (!supportsCustomHighlights()) return;
            CSS.highlights.delete('muse-sentence-active');
            CSS.highlights.delete('muse-unit-active');
          };
          const clearOverlay = () => {
            if (overlay) overlay.replaceChildren();
          };
          const ensureOverlay = () => {
            if (overlay) return overlay;
            overlay = document.getElementById('muse-highlight-overlay');
            if (overlay) return overlay;
            overlay = document.createElement('div');
            overlay.id = 'muse-highlight-overlay';
            overlay.dataset.museSkip = 'true';
            overlay.setAttribute('aria-hidden', 'true');
            document.body.appendChild(overlay);
            return overlay;
          };
          const drawRects = (range, className) => {
            if (!range) return;
            const layer = ensureOverlay();
            Array.from(range.getClientRects()).forEach((rect) => {
              if (rect.width <= 0 || rect.height <= 0) return;
              const piece = document.createElement('i');
              piece.className = className;
              piece.style.left = `${'$'}{rect.left}px`;
              piece.style.top = `${'$'}{rect.top}px`;
              piece.style.width = `${'$'}{rect.width}px`;
              piece.style.height = `${'$'}{rect.height}px`;
              layer.appendChild(piece);
            });
          };
          const drawHighlights = () => {
            clearCssHighlights();
            clearOverlay();
            if (supportsCustomHighlights()) {
              if (activeSentenceRange) CSS.highlights.set('muse-sentence-active', new Highlight(activeSentenceRange));
              if (activeUnitRange) CSS.highlights.set('muse-unit-active', new Highlight(activeUnitRange));
              return;
            }
            drawRects(activeSentenceRange, 'muse-sentence-rect');
            drawRects(activeUnitRange, 'muse-unit-rect');
          };
          const clearHighlights = () => {
            activeSentenceRange = null;
            activeUnitRange = null;
            clearCssHighlights();
            clearOverlay();
          };
          const followRange = (range, force) => {
            if (!range) return;
            const paged = root.classList.contains('muse-paged');
            if (paged) {
              const scroller = document.getElementById('muse-viewport');
              if (!scroller) return;
              const width = Math.max(1, scroller.clientWidth || window.innerWidth);
              const rect = Array.from(range.getClientRects()).find((item) => item.width > 0 && item.height > 0);
              if (!rect) return;
              const page = Math.max(0, Math.floor((scroller.scrollLeft + rect.left) / width));
              const target = page * width;
              if (Math.abs(scroller.scrollLeft - target) > 1) {
                scroller.scrollLeft = target;
              }
              return;
            }
            if (!force && window.__museUserScrollCooldownUntil && Date.now() < window.__museUserScrollCooldownUntil) {
              if (window.MuseReader && window.MuseReader.onUserScrollAway) {
                window.MuseReader.onUserScrollAway(true);
              }
              return;
            }
            if (window.MuseReader && window.MuseReader.onUserScrollAway) {
              window.MuseReader.onUserScrollAway(false);
            }
            const scroller = document.scrollingElement || document.documentElement;
            const rect = range.getBoundingClientRect();
            if (rect.width <= 0 || rect.height <= 0) return;
            const target = Math.max(0, scroller.scrollTop + rect.top - window.innerHeight * 0.34);
            if (Math.abs(scroller.scrollTop - target) > 1) {
              scroller.scrollTo({ top: target, behavior: window.__museReduceMotion ? 'auto' : 'smooth' });
            }
          };
          const applyHighlight = (unitIndex, sentenceIndex, autoFollow) => {
            if (state.unit === unitIndex && state.sentence === sentenceIndex && state.autoFollow === autoFollow) return;
            const previousSentence = state.sentence;
            const wasAutoFollow = state.autoFollow;
            const sentenceRange = sentenceIndex >= 0 ? rangeFor(sentenceRanges[sentenceIndex]) : null;
            const unitRange = unitIndex >= 0 ? rangeFor(unitRanges[unitIndex]) : null;
            activeSentenceRange = sentenceRange;
            activeUnitRange = unitRange;
            drawHighlights();
            if (autoFollow && (!wasAutoFollow || previousSentence !== sentenceIndex)) {
              followRange(sentenceRange || unitRange);
            }
            state.unit = unitIndex;
            state.sentence = sentenceIndex;
            state.autoFollow = autoFollow;
          };
          window.__museHighlightIndex = true;
          window.__museReadAlongState = state;
          window.__museApplyHighlight = applyHighlight;
          window.__museClearHighlights = clearHighlights;
          window.__museResumeFollow = () => {
            window.__museUserScrollCooldownUntil = 0;
            if (window.MuseReader && window.MuseReader.onUserScrollAway) {
              window.MuseReader.onUserScrollAway(false);
            }
            followRange(activeSentenceRange || activeUnitRange, true);
          };
          window.__museRefreshHighlightOverlay = () => {
            if (!supportsCustomHighlights()) drawHighlights();
          };
          window.__museInvalidateHighlightRanges = () => {
            const request = { unit: state.unit, sentence: state.sentence, autoFollow: state.autoFollow };
            textNodes = null;
            state.unit = -2;
            state.sentence = -2;
            clearHighlights();
            if (request.unit >= 0 || request.sentence >= 0) {
              applyHighlight(request.unit, request.sentence, false);
            }
          };
          const pending = window.__musePendingHighlight;
          if (pending) {
            delete window.__musePendingHighlight;
            applyHighlight(pending.unit, pending.sentence, pending.autoFollow);
          }
        })();
    """.trimIndent()
}

internal fun shouldFollowActiveText(autoFollow: Boolean, isPlaying: Boolean): Boolean = autoFollow && isPlaying

internal fun buildPrecomputedHighlightScript(
    textIndex: ReadAlongTextIndex,
    activeUnitIndex: Int,
    activeSentenceIndex: Int,
    autoFollow: Boolean
): String {
    val validSentence = activeSentenceIndex in textIndex.sentenceRanges.indices &&
        !textIndex.sentenceRanges[activeSentenceIndex].isEmpty()
    val validUnit = activeUnitIndex in textIndex.unitRanges.indices &&
        !textIndex.unitRanges[activeUnitIndex].isEmpty()
    val sentence = if (validSentence) activeSentenceIndex else -1
    val unit = if (validUnit) activeUnitIndex else -1
    return """
        (() => {
          const request = { unit: $unit, sentence: $sentence, autoFollow: $autoFollow };
          if (window.__museApplyHighlight) {
            window.__museApplyHighlight(request.unit, request.sentence, request.autoFollow);
          } else {
            window.__musePendingHighlight = request;
          }
        })();
    """.trimIndent()
}

private fun annotationsToJson(annotations: List<ReadAlongAnnotation>): String {
    val array = JSONArray()
    annotations.forEach { ann ->
        array.put(
            JSONObject().apply {
                put("id", ann.id)
                put("start", ann.charStart)
                put("end", ann.charEnd)
                put("color", ann.color.name.lowercase())
                put("href", ann.chapterHref)
                put("elementId", ann.elementId.orEmpty())
                put("note", ann.note)
            }
        )
    }
    return array.toString()
}
