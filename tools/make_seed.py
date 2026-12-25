#!/usr/bin/env python3
"""Convert The Anapestic Anchor DOCX into the Anchor Studio seed course graph (JSON asset).
Usage: make_seed.py <textbook.docx> <output.json>
Nodes: parts -> chapters (Week/Mechanics/Appendix) -> sections (Heading 2).
Blocks: prose / table / callout / verse / heading, preserving document order incl. tables.
"""
import json, re, sys
from docx import Document
from docx.oxml.ns import qn

src, out = sys.argv[1], sys.argv[2]
doc = Document(src)

nodes = []
order_counter = [0]
def add_node(nid, parent, ntype, title):
    order_counter[0] += 1
    n = {"id": nid, "parent": parent, "order": order_counter[0], "type": ntype,
         "title": title, "blocks": []}
    nodes.append(n)
    return n

# Fixed roots
add_node("FM", "", "part", "Front Matter")
add_node("PART1", "", "part", "Part I — The Six-Week Curriculum")
add_node("PART2", "", "part", "Part II — The Mechanics of Rhythm and Rhyme")
add_node("PART3", "", "part", "Part III — Assessment, Accessibility, and Back Matter")

current_chapter = add_node("FM-PREFACE", "FM", "chapter", "Preface and Introduction")
current = current_chapter
section_idx = 0
pending_kicker = ""

def chapter_id(kicker, title):
    k = kicker.strip()
    m = re.search(r"Week (\d+)", k)
    if m: return f"W{m.group(1)}", "PART1"
    m = re.search(r"Chapter (\d+)", k)
    if m: return f"M{m.group(1)}", "PART2"
    m = re.search(r"Appendix ([A-F])", title)
    if m: return f"APP-{m.group(1)}", "PART3"
    if title.startswith("Index"): return "INDEX", "PART3"
    if "Assessment" in title and "Back Matter" not in title: return "PART3-ASSESS", "PART3"
    if "Accessibility" in title: return "PART3-ACCESS", "PART3"
    if "Introduction" in title: return "FM-INTRO", "FM"
    slug = re.sub(r"[^A-Z0-9]+", "-", title.upper()).strip("-")[:28]
    parent = "PART1" if k == "PART I" else "PART2" if k == "PART II" else "PART3" if "PART III" in k or "Back" in k else "FM"
    return f"{parent}-{slug}", parent

body = doc.element.body
for child in body.iterchildren():
    if child.tag == qn('w:p'):
        # find matching paragraph object by element identity via text/style from xml
        texts = [t.text or "" for t in child.iter() if t.tag == qn('w:t')]
        text = "".join(texts).strip()
        if not text:
            continue
        pstyle = ""
        pPr = child.find(qn('w:pPr'))
        if pPr is not None:
            ps = pPr.find(qn('w:pStyle'))
            if ps is not None:
                pstyle = ps.get(qn('w:val')) or ""
        # python-docx style ids: normalize
        style = pstyle.replace(" ", "")
        if style == "Kicker":
            pending_kicker = text
            continue
        if style == "ChapterTitle":
            if text in ("The Six-Week Curriculum", "The Mechanics of Rhythm and Rhyme",
                        "Assessment, Accessibility, and Back Matter"):
                # part title page: attach intro prose to the part node
                current_chapter = next(n for n in nodes if n["title"].endswith(text) or text in n["title"])
                current = current_chapter
                pending_kicker = ""
                continue
            nid, parent = chapter_id(pending_kicker, text)
            if any(n["id"] == nid for n in nodes):
                nid = nid + "-2"
            current_chapter = add_node(nid, parent, "chapter", text)
            current = current_chapter
            section_idx = 0
            pending_kicker = ""
            continue
        if style in ("Heading1",):
            if text in ("Contents", "List of Tables and Figures"):
                current = add_node("FM-" + re.sub(r"[^A-Z]+", "-", text.upper()).strip("-")[:20],
                                   "FM", "chapter", text)
                current_chapter = current
                section_idx = 0
                continue
            current["blocks"].append({"type": "heading", "text": text})
            continue
        if style == "Heading2":
            section_idx += 1
            nid = f"{current_chapter['id']}.{section_idx}"
            current = add_node(nid, current_chapter["id"], "section", text)
            continue
        if style in ("TOCEntry", "TOCPart"):
            current["blocks"].append({"type": "prose", "text": text})
            continue
        btype = "prose"
        if style in ("QuoteCustom", "SmallNote"):
            btype = "callout"
        elif style == "CaptionCustom":
            btype = "caption"
        elif style in ("ListBullet", "ListNumber"):
            text = "• " + text
        current["blocks"].append({"type": btype, "text": text})
    elif child.tag == qn('w:tbl'):
        rows = []
        for tr in child.findall(qn('w:tr')):
            cells = []
            for tc in tr.findall(qn('w:tc')):
                cell_text = " ".join((t.text or "") for t in tc.iter() if t.tag == qn('w:t')).strip()
                cells.append(re.sub(r"\s+", " ", cell_text))
            if any(cells):
                rows.append(" | ".join(cells))
        if rows:
            # Single-cell tables in the manuscript are callout boxes, not data tables.
            if len(rows) == 1 and "|" not in rows[0]:
                current["blocks"].append({"type": "callout", "text": rows[0]})
            else:
                current["blocks"].append({"type": "table", "text": "\n".join(rows)})

# Drop empty front-matter duplicates with no blocks and no children
parents = {n["parent"] for n in nodes}
nodes = [n for n in nodes if n["blocks"] or n["id"] in parents or n["type"] == "part"]

words = sum(len(b["text"].split()) for n in nodes for b in n["blocks"]) + \
        sum(len(n["title"].split()) for n in nodes)
tables = sum(1 for n in nodes for b in n["blocks"] if b["type"] == "table")
graph = {"format": "anchor-studio-graph", "version": 1,
         "title": "The Anapestic Anchor: Lyrics, Rhythm & Cognitive Poetics",
         "nodes": nodes}
with open(out, "w", encoding="utf-8") as f:
    json.dump(graph, f, ensure_ascii=False)
print(f"nodes={len(nodes)} words={words} tables={tables} bytes={len(json.dumps(graph, ensure_ascii=False))}")
for n in nodes:
    if n["type"] in ("part", "chapter"):
        print(n["id"], "|", n["title"], "| blocks:", len(n["blocks"]))
