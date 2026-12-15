"""Builds LW_train_extractor.ipynb: a self-contained Google Colab notebook that trains, checks and packages LW's
message-reading model. The training scripts are copied in verbatim, so the notebook always matches this folder.
Run `python3 ml/make_notebook.py` after changing any script here."""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
SCRIPTS = ["prompts.py", "make_dataset.py", "finetune.py", "evaluate.py", "merge.py", "convert.py", "bundle.py"]


def md(text): return {"cell_type": "markdown", "metadata": {}, "source": text.strip("\n").splitlines(keepends=True)}
def code(text): return {"cell_type": "code", "metadata": {}, "execution_count": None, "outputs": [], "source": text.strip("\n").splitlines(keepends=True)}


cells = [
    md("""
# Train LW's message-reading model

This notebook builds **`lw-extractor.task`**: Gemma 3 270M, fine-tuned to read Indian bank and UPI messages and
to turn questions into LW query plans. LW ships it to every phone through Google Play.

Training uses **only synthetic, generated messages**. No real messages, nothing from any phone.

**Before you press Run all (one time):**
1. **Runtime → Change runtime type → T4 GPU** (free) → Save.
2. Open [huggingface.co/google/gemma-3-270m-it](https://huggingface.co/google/gemma-3-270m-it), sign in, and accept
   Google's Gemma terms (approval is instant).
3. Create a **Read** token at [huggingface.co/settings/tokens](https://huggingface.co/settings/tokens). In Colab, click
   the **key icon** on the left → **Add new secret** → name `HF_TOKEN`, paste the token, turn on **Notebook access**.

Then **Runtime → Run all**. It takes roughly 45–75 minutes on a T4; your browser downloads `lw-extractor.task`
(~300 MB) at the end. Keep this tab open until then.
"""),
    code("""
# 1. Check the GPU and the Hugging Face token
import os, subprocess
from google.colab import userdata
gpu = subprocess.run(["nvidia-smi", "--query-gpu=name,memory.total", "--format=csv,noheader"], capture_output=True, text=True).stdout.strip()
assert gpu, "No GPU. Runtime → Change runtime type → T4 GPU, then Runtime → Run all again."
try:
    os.environ["HF_TOKEN"] = userdata.get("HF_TOKEN")
except Exception:
    raise SystemExit("Add your Hugging Face token as a Colab secret named HF_TOKEN (key icon on the left), with Notebook access on.")
print("GPU:", gpu, "| token found")
os.makedirs("/content/lw", exist_ok=True)
%cd /content/lw
"""),
    code("""
# 2. Training libraries (pinned versions this notebook was written against)
!pip install -q "transformers==4.56.2" "trl==0.21.0" "peft==0.17.1" "datasets==4.0.0" "accelerate==1.10.1"
"""),
    md("## The training scripts\nCopied from LW's `ml/` folder. You don't need to change anything."),
]
for name in SCRIPTS:
    cells.append(code(f"%%writefile {name}\n" + (HERE / name).read_text()))

cells += [
    code("""
# 3. Generate the synthetic training data
!python make_dataset.py --out out/data
"""),
    code("""
# 4. Fine-tune (the long step)
!python finetune.py --data out/data --out out/lora
"""),
    code("""
# 5. Check it against LW's acceptance bar (same validation the app applies)
!python evaluate.py --data out/data --model out/lora --limit 600
"""),
    code("""
# 6. Merge the fine-tuned weights into the base model
!python merge.py --lora out/lora --out out/merged
"""),
    code("""
# 7. Convert for phones. Google's converter needs older library versions, so it gets its own environment.
!pip install -q uv
!uv venv -q --python 3.12 /content/env-convert
!uv pip install -q --python /content/env-convert/bin/python "torch==2.8.0" "ai-edge-torch==0.6.0" --extra-index-url https://download.pytorch.org/whl/cpu --index-strategy unsafe-best-match
!/content/env-convert/bin/python convert.py --merged out/merged --out out/tflite
"""),
    code("""
# 8. Package as a .task file with Gemma's chat template (what LW's on-device runtime loads)
!uv venv -q --python 3.12 /content/env-bundle
!uv pip install -q --python /content/env-bundle/bin/python "mediapipe==0.10.21"
!/content/env-bundle/bin/python bundle.py --tflite out/tflite --merged out/merged --out out/lw-extractor.task
"""),
    code("""
# 9. Download it
import json
from google.colab import files
report = json.load(open("out/lora/eval.json"))
print("Passes LW's acceptance bar." if report["passes"] else "WARNING: below LW's acceptance bar. Fine for testing; don't ship it.")
files.download("out/lw-extractor.task")
"""),
    md("""
## Next
Your browser is downloading **`lw-extractor.task`**. Put it on your Mac (Downloads is fine) and tell Claude.
It goes into `ai_extractor/src/main/assets/extractor/` and ships with LW through Google Play.
"""),
]

nb = {
    "nbformat": 4, "nbformat_minor": 5,
    "metadata": {
        "accelerator": "GPU", "colab": {"provenance": [], "gpuType": "T4"},
        "kernelspec": {"display_name": "Python 3", "name": "python3"}, "language_info": {"name": "python"},
    },
    "cells": cells,
}
out = HERE / "LW_train_extractor.ipynb"
out.write_text(json.dumps(nb, indent=1, ensure_ascii=False) + "\n")
print("wrote", out)
