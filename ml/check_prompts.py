"""Fails if the Python prompts drift from the Kotlin ones the app sends. Run from the repo root or ml/."""
import re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "ml"))
from prompts import QUERY_SPEC, extraction_prompt  # noqa: E402


def kotlin_raw(path, start):
    src = (ROOT / path).read_text()
    i = src.index(start) + len(start)
    return src[i:src.index('"""', i)]


spec = kotlin_raw("engine/assistant/src/main/kotlin/app/localwealth/engine/assistant/QueryPlan.kt", 'const val PROMPT_SPEC = """')
build = kotlin_raw("ai/src/main/kotlin/app/localwealth/ai/ExtractionPrompt.kt", 'fun build(sender: String?, body: String): String = """')
kotlin_extraction = build.replace('${sender ?: "unknown"}', "{S}").replace("${body.take(600)}", "{B}")
python_extraction = extraction_prompt("{S}", "{B}")

ok = True
if spec != QUERY_SPEC:
    print("QUERY_SPEC differs from QueryPlan.PROMPT_SPEC"); ok = False
if kotlin_extraction != python_extraction:
    print("extraction_prompt differs from ExtractionPrompt.build"); ok = False
    for a, b in zip(kotlin_extraction.splitlines(), python_extraction.splitlines()):
        if a != b: print(" kotlin:", a, "\n python:", b)
print("prompts in sync" if ok else "update ml/prompts.py, then retrain")
sys.exit(0 if ok else 1)
