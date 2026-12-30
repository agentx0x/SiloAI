package com.aihub.proxyapp.ui.webview

import android.webkit.WebView
import org.json.JSONObject

object PromptInjector {

    fun injectPrompt(
        webView: WebView,
        promptText: String,
        autoSubmit: Boolean = false,
        onResult: (Boolean) -> Unit = {},
    ) {
        val quoted = JSONObject.quote(promptText)
        val submitFlag = if (autoSubmit) "true" else "false"
        val script = """
            (function() {
              var text = $quoted;
              var selectors = [
                '#prompt-textarea',
                'div.ProseMirror[contenteditable="true"]',
                'rich-textarea .ql-editor[contenteditable="true"]',
                'textarea[data-testid*="prompt"]',
                'textarea[placeholder]',
                'div[contenteditable="true"][role="textbox"]',
                'div[contenteditable="true"]',
                'textarea'
              ];
              var el = null;
              for (var i = 0; i < selectors.length; i++) {
                var nodes = document.querySelectorAll(selectors[i]);
                for (var j = 0; j < nodes.length; j++) {
                  var n = nodes[j];
                  var rect = n.getBoundingClientRect();
                  if (rect.width > 40 && rect.height > 16 && !n.disabled) {
                    el = n;
                    break;
                  }
                }
                if (el) break;
              }
              if (!el) return false;
              el.focus();
              if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
                var proto = Object.getPrototypeOf(el);
                var desc = Object.getOwnPropertyDescriptor(proto, 'value');
                if (desc && desc.set) {
                  desc.set.call(el, text);
                } else {
                  el.value = text;
                }
                el.dispatchEvent(new Event('input', { bubbles: true }));
                el.dispatchEvent(new Event('change', { bubbles: true }));
              } else {
                try {
                  document.execCommand('selectAll', false, null);
                  var ok = document.execCommand('insertText', false, text);
                  if (!ok) {
                    el.textContent = text;
                    el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text, inputType: 'insertText' }));
                  }
                } catch (e) {
                  el.textContent = text;
                  el.dispatchEvent(new Event('input', { bubbles: true }));
                }
              }
              if ($submitFlag) {
                setTimeout(function() {
                  var btnSelectors = [
                    'button[data-testid="send-button"]',
                    'button[aria-label*="Send"]',
                    'button[aria-label*="Submit"]',
                    'button[type="submit"]'
                  ];
                  for (var k = 0; k < btnSelectors.length; k++) {
                    var btn = document.querySelector(btnSelectors[k]);
                    if (btn && !btn.disabled) {
                      btn.click();
                      return;
                    }
                  }
                  el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                }, 180);
              }
              return true;
            })();
        """.trimIndent()

        webView.evaluateJavascript(script) { raw ->
            onResult(raw?.trim() == "true")
        }
    }

    fun readSelection(
        webView: WebView,
        onResult: (String) -> Unit,
    ) {
        val script = """
            (function() {
              try {
                return (window.getSelection() ? window.getSelection().toString() : '').trim();
              } catch (e) {
                return '';
              }
            })();
        """.trimIndent()
        webView.evaluateJavascript(script) { raw ->
            val decoded = if (raw.isNullOrBlank() || raw == "null") {
                ""
            } else {
                runCatching { JSONObject("{\"v\":$raw}").optString("v", "") }.getOrDefault("")
            }
            onResult(decoded.trim())
        }
    }
}
