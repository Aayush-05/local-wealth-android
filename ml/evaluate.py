"""Scores a model on the test split using the same acceptance rules as the app (ai/ExtractionPrompt.kt)."""
import argparse, json, re
import torch
from transformers import AutoModelForCausalLM, AutoTokenizer
from peft import AutoPeftModelForCausalLM


def body_of(prompt):
    prompt = prompt[0]["content"] if isinstance(prompt, list) else prompt
    return prompt.split("Message: ", 1)[1].rsplit("\nJSON:", 1)[0] if "Message: " in prompt else None


def verified(value, body):
    """Mirror of verifiedMoney(): the number must literally appear in the message."""
    if value is None: return None
    clean = re.sub(r"[^0-9.]", "", str(value).replace(",", "")).rstrip(".")
    if not clean: return None
    whole = clean.split(".")[0]
    return clean if re.search(rf"(?<![0-9]){re.escape(whole)}(?:\.[0-9]{{1,2}})?(?![0-9])", body.replace(",", "")) else None


def first_json(text):
    s, e = text.find("{"), text.rfind("}")
    if s < 0 or e <= s: return None
    try: return json.loads(text[s:e + 1])
    except json.JSONDecodeError: return None


def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--data", default="out/data"); ap.add_argument("--model", default="out/lora"); ap.add_argument("--limit", type=int, default=2000)
    a = ap.parse_args()
    tok = AutoTokenizer.from_pretrained(a.model)
    bf16 = torch.cuda.is_available() and torch.cuda.is_bf16_supported()
    model = AutoPeftModelForCausalLM.from_pretrained(a.model, torch_dtype=torch.bfloat16 if bf16 else torch.float32, device_map="auto")
    stats = dict(n=0, amount_ok=0, dir_ok=0, wrong_amount_accepted=0, neg=0, neg_wrong=0, q=0, q_ok=0)
    for line in list(open(f"{a.data}/test.jsonl"))[: a.limit]:
        ex = json.loads(line)
        # Same wrapping the .task bundle applies on the phone.
        ids = tok.apply_chat_template(ex["prompt"], add_generation_prompt=True, return_tensors="pt", return_dict=True).to(model.device)
        out = model.generate(**ids, max_new_tokens=160, do_sample=False)
        got = first_json(tok.decode(out[0][ids["input_ids"].shape[1]:], skip_special_tokens=True)) or {}
        want = json.loads(ex["completion"][0]["content"])
        body = body_of(ex["prompt"])
        if body is None:
            stats["q"] += 1; stats["q_ok"] += int(got.get("intent") == want.get("intent"))
        elif not want.get("financial"):
            stats["neg"] += 1; stats["neg_wrong"] += int(bool(got.get("financial")))
        else:
            stats["n"] += 1
            v = verified(got.get("amount"), body)
            w = re.sub(r"[^0-9.]", "", want["amount"].replace(",", ""))
            stats["amount_ok"] += int(v is not None and float(v) == float(w))
            stats["wrong_amount_accepted"] += int(v is not None and float(v) != float(w))
            stats["dir_ok"] += int(got.get("direction") == want.get("direction"))
    r = lambda x, n: x / max(n, 1)
    report = {
        "amount exact": r(stats["amount_ok"], stats["n"]), "direction": r(stats["dir_ok"], stats["n"]),
        "wrong amount accepted": stats["wrong_amount_accepted"], "negatives marked financial": r(stats["neg_wrong"], stats["neg"]),
        "query intent": r(stats["q_ok"], stats["q"]),
    }
    # The acceptance bar from ml/README.md. A model that misses it must not ship.
    bar = [report["amount exact"] >= 0.98, report["direction"] >= 0.97, report["wrong amount accepted"] == 0,
           report["negatives marked financial"] <= 0.01, report["query intent"] >= 0.90]
    for k, v in report.items(): print(f"{k:>28}: {v:.1%}" if isinstance(v, float) else f"{k:>28}: {v}")
    print("PASSES the acceptance bar" if all(bar) else "FAILS the acceptance bar: train longer or add examples before shipping")
    json.dump({**report, "passes": all(bar)}, open(f"{a.model}/eval.json", "w"), indent=2)


if __name__ == "__main__":
    main()
