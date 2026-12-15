"""Prompts, kept byte-for-byte in step with the Kotlin side (check_prompts.py verifies this; CI runs it).

- ai/src/main/kotlin/app/localwealth/ai/ExtractionPrompt.kt  (build)
- engine/assistant/src/main/kotlin/app/localwealth/engine/assistant/QueryPlan.kt  (PROMPT_SPEC)
"""


def extraction_prompt(sender: str | None, body: str) -> str:
    return (
        "Extract the transaction from this Indian bank or payment message. Reply with JSON only, no other text.\n"
        "Fields: financial (true if money moved, failed, or a balance/bill is stated; false for OTPs and ads), kind (transaction|failed|refund|balance),\n"
        "amount (number as written), direction (debit|credit), account_last4, counterparty (who was paid or who paid), reference, balance (number as written).\n"
        "Use null when a field is missing. Never guess.\n"
        f"Sender: {sender or 'unknown'}\n"
        f"Message: {body[:600]}\n"
        "JSON:"
    )


QUERY_SPEC = """You turn questions about personal finances into a JSON plan. Reply with JSON only.
Fields: intent (sum|count|average|list|largest|top_merchants|top_categories|compare|subscriptions|price_increases|afford|balance),
merchant (string), category (string), direction (debit|credit), period (phrase like "last month", "this year", "diwali week", "last 30 days", "2025-10"),
comparePeriod (phrase), amountRupees (number), limit (number).
Examples:
Q: How much did I spend on Zomato during Diwali week? -> {"intent":"sum","merchant":"Zomato","period":"diwali week"}
Q: Top 3 categories last month -> {"intent":"top_categories","period":"last month","limit":3}
Q: Did I spend more on food this month than last month? -> {"intent":"compare","category":"Food & Dining","period":"this month","comparePeriod":"last month"}
Q: Can I afford a 60000 phone in March? -> {"intent":"afford","amountRupees":60000,"period":"march"}
Q: Which subscriptions got costlier? -> {"intent":"price_increases"}
Q: How much salary did I get this year? -> {"intent":"sum","category":"Salary","direction":"credit","period":"this year"}"""


def query_prompt(question: str) -> str:
    return f"{QUERY_SPEC}\nQ: {question[:300]} ->"


def chat(prompt: str, completion: str | None = None) -> dict:
    """Conversational example. TRL applies Gemma's chat template, exactly as the .task bundle does on the phone:
    <start_of_turn>user\n{prompt}<end_of_turn>\n<start_of_turn>model\n{completion}<end_of_turn>"""
    ex = {"prompt": [{"role": "user", "content": prompt}]}
    if completion is not None:
        ex["completion"] = [{"role": "assistant", "content": completion}]
    return ex
