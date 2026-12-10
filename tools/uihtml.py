#!/usr/bin/env python3
"""One structural reader for the app's html pages, shared by the manifest and its check.

Why this exists: the first version of tools/check_ui_manifest.py counted strings inside a
file - text.count('class="card"'), text.count('<'), the substring awOpenTool('x') anywhere -
and that is the same defect the settings-row check had: the thing can disappear while the
string survives somewhere else, or a number can be met by unrelated markup. So the manifest
and the check both read the document as a document now: elements, their attributes, their
class tokens, their ids, their text nodes, and the js calls an element's own attribute makes.

Metrics are named by what they select, not by a substring:
  class:<token>    elements whose class attribute carries that token
  attr:<name>      elements carrying that attribute
  tag:<name>       elements with that tag
  text:<glyph>     text nodes containing the glyph
  call:<name>      distinct js entry codes an element's attribute calls, e.g. call:awOpenTool
"""
from html.parser import HTMLParser
import re

CALL = re.compile(r"([A-Za-z0-9_]+)\('([A-Za-z0-9_]+)'\)")
# A call that sits in a comment is not a call: a dead line of js used to satisfy the old
# string test, so the script text is stripped of comments before it is scanned.
JS_BLOCK_COMMENT = re.compile(r'/\*.*?\*/', re.S)
JS_LINE_COMMENT = re.compile(r'(^|[^:])//[^\n]*')


def strip_js_comments(text):
    text = JS_BLOCK_COMMENT.sub(' ', text)
    return JS_LINE_COMMENT.sub(r'\1 ', text)


class Doc(HTMLParser):
    def __init__(self):
        HTMLParser.__init__(self, convert_charrefs=True)
        self.elements = 0
        self.tags = {}
        self.attrs = {}
        self.classes = {}
        self.ids = []
        self.texts = []
        self.calls = {}          # js function name -> set of codes its call sites pass
        self.call_sites = {}     # (function, code) -> number of call sites

    def _start(self, tag, attrs):
        self.elements += 1
        self.tags[tag] = self.tags.get(tag, 0) + 1
        for k, v in attrs:
            self.attrs[k] = self.attrs.get(k, 0) + 1
            if k == 'id' and v:
                self.ids.append(v)
            if k == 'class' and v:
                for c in v.split():
                    self.classes[c] = self.classes.get(c, 0) + 1
            if v and '(' in v:
                self._calls(v)

    def handle_starttag(self, tag, attrs):
        self._start(tag, attrs)

    def handle_startendtag(self, tag, attrs):
        self._start(tag, attrs)

    def _calls(self, text):
        for fn, code in CALL.findall(text):
            self.calls.setdefault(fn, set()).add(code)
            k = (fn, code)
            self.call_sites[k] = self.call_sites.get(k, 0) + 1

    def handle_data(self, data):
        if data.strip():
            self.texts.append(data)
            # a call inside the page's own script is still a call the page makes: the FAB
            # buttons in tools/index.html wire awOpenTool in JS, not in an onclick attribute.
            if '(' in data:
                self._calls(strip_js_comments(data))


def read(text):
    d = Doc()
    d.feed(text)
    d.close()
    return d


def metrics(doc, wanted):
    """The named metrics, for the metric names a manifest row records."""
    out = {}
    for name in wanted:
        kind, _, key = name.partition(':')
        if kind == 'class':
            n = doc.classes.get(key, 0)
        elif kind == 'attr':
            n = doc.attrs.get(key, 0)
        elif kind == 'tag':
            n = doc.tags.get(key, 0)
        elif kind == 'text':
            n = sum(1 for t in doc.texts if key in t)
        elif kind == 'call':
            n = len(doc.calls.get(key) or ())
        else:
            raise SystemExit('unknown metric kind in %r' % name)
        if n:
            out[name] = n
    return out


def tool_entries(doc):
    """The tool codes the page calls, from an element attribute or from its own script."""
    return set(doc.calls.get('awOpenTool') or ())


def tool_call_sites(doc):
    """code -> how many places call it, so one call site going missing is visible."""
    out = {}
    for (fn, code), n in doc.call_sites.items():
        if fn == 'awOpenTool':
            out[code] = out.get(code, 0) + n
    return out


MARKERS = ('class:card', 'call:awOpenTool', 'text:◈', 'attr:data-id', 'tag:img', 'class:chip')
