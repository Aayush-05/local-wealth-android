"""Builds training data from templates. Every example is synthetic: no real messages.

Extraction examples are generated from message templates that cover the formats Indian banks, card issuers,
wallets and UPI apps use, with random amounts, accounts, merchants, dates and references. Negatives (OTPs,
promotions, delivery updates) teach the model to answer {"financial": false}.
"""
import argparse, json, random, string
from pathlib import Path
from prompts import chat, extraction_prompt, query_prompt

R = random.Random(42)
BANKS = [("HDFC Bank", "AX-HDFCBK"), ("ICICI Bank", "JD-ICICIT"), ("SBI", "VM-SBIINB"), ("Axis Bank", "AD-AXISBK"),
         ("Kotak", "VK-KOTAKB"), ("IDFC FIRST", "BZ-IDFCFB"), ("Yes Bank", "AX-YESBNK"), ("PNB", "VM-PNBSMS"),
         ("Bank of Baroda", "BP-BOBTXN"), ("Federal Bank", "AD-FEDBNK"), ("AU Bank", "VM-AUBANK"), ("IndusInd", "AX-INDUSB")]
MERCHANTS = ["SWIGGY", "Zomato", "AMAZON PAY", "Flipkart", "BLINKIT", "Zepto", "UBER INDIA", "OLA", "Rapido", "DMART",
             "Reliance Fresh", "Starbucks", "NETFLIX.COM", "Spotify", "BookMyShow", "IRCTC", "MakeMyTrip", "Apollo Pharmacy",
             "BigBasket", "Myntra", "Nykaa", "Croma", "Decathlon", "BESCOM", "Airtel", "Jio Recharge", "ACT Fibernet"]
PEOPLE = ["RAHUL SHARMA", "PRIYA S", "Amit Kumar", "SNEHA REDDY", "MOHAMMED ASIF", "Anjali Verma", "KARAN MEHTA"]


def amt():
    v = R.choice([R.randint(20, 999), R.randint(1000, 9999), R.randint(10000, 150000)])
    return v + (R.choice([0, 0, 0, 50, 99]) / 100)


def fmt(v, style):
    if style == 0: return f"{v:.2f}"
    if style == 1: return f"{v:,.2f}"
    return f"{int(v)}" if v == int(v) else f"{v:.2f}"


def ref(): return "".join(R.choices(string.digits, k=12))
def last4(): return "".join(R.choices(string.digits, k=4))
def date(): return f"{R.randint(1, 28):02d}-{R.choice(['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'])}-{R.choice(['25','26'])}"


def extraction_examples(n):
    out = []
    for _ in range(n):
        bank, sender = R.choice(BANKS)
        a, acct, rf, style = amt(), last4(), ref(), R.randint(0, 2)
        a_s = fmt(a, style)
        bal = amt() * 3
        m = R.choice(MERCHANTS); p = R.choice(PEOPLE)
        cur = R.choice(["Rs.", "Rs ", "INR ", "₹"])
        kind = R.choices(["upi_debit", "card", "credit", "failed", "refund", "atm", "emi"], [30, 20, 15, 8, 7, 8, 12])[0]
        if kind == "upi_debit":
            who = R.choice([m, p])
            body = R.choice([
                f"{cur}{a_s} debited from A/c XX{acct} on {date()} to VPA {who.lower().replace(' ', '')}@ok{R.choice(['axis','hdfc','sbi'])} (UPI Ref No {rf}). If not you, call 1800.",
                f"Your a/c no. XXXX{acct} is debited for {cur}{a_s} on {date()} and credited to {who} (UPI Ref no {rf}).",
                f"Sent {cur}{a_s} From {bank} A/C *{acct} To {who} On {date()} Ref {rf}",
            ])
            y = dict(financial=True, kind="transaction", amount=a_s, direction="debit", account_last4=acct, counterparty=who, reference=rf, balance=None)
        elif kind == "card":
            body = f"{cur}{a_s} spent on {bank} Card x{acct} at {m} on {date()}. Avl Lmt: {cur}{fmt(bal, 1)}. Not you? Call 1800"
            y = dict(financial=True, kind="transaction", amount=a_s, direction="debit", account_last4=acct, counterparty=m, reference=None, balance=None)
        elif kind == "credit":
            body = R.choice([
                f"Dear Customer, {cur}{a_s} credited to your A/c XX{acct} on {date()} by {p}. Avl Bal {cur}{fmt(bal, 1)}",
                f"A/c *{acct} Credited for {cur}{a_s} on {date()} by NEFT-{p}. Total Bal: {cur}{fmt(bal, 1)} CR",
            ])
            y = dict(financial=True, kind="transaction", amount=a_s, direction="credit", account_last4=acct, counterparty=p, reference=None, balance=fmt(bal, 1))
        elif kind == "failed":
            body = f"Your UPI transaction of {cur}{a_s} to {m} on {date()} has failed. Amount debited, if any, will be refunded in 5 working days."
            y = dict(financial=True, kind="failed", amount=a_s, direction="debit", account_last4=None, counterparty=m, reference=None, balance=None)
        elif kind == "refund":
            body = f"Refund of {cur}{a_s} from {m} has been credited to your {bank} Card XX{acct} on {date()}."
            y = dict(financial=True, kind="refund", amount=a_s, direction="credit", account_last4=acct, counterparty=m, reference=None, balance=None)
        elif kind == "atm":
            body = f"{cur}{a_s} withdrawn from ATM using {bank} Debit Card XX{acct} on {date()}. Avl bal {cur}{fmt(bal, 1)}"
            y = dict(financial=True, kind="transaction", amount=a_s, direction="debit", account_last4=acct, counterparty=None, reference=None, balance=fmt(bal, 1))
        else:
            lender = R.choice(["HDFC LTD", "Bajaj Finance", "Tata Capital", "LIC HFL"])
            body = f"{bank} Acct XX{acct} debited for {cur}{a_s} on {date()}; {lender} EMI credited. UPI:{rf}."
            y = dict(financial=True, kind="transaction", amount=a_s, direction="debit", account_last4=acct, counterparty=f"{lender} EMI", reference=rf, balance=None)
        out.append(chat(extraction_prompt(sender, body), json.dumps(y, ensure_ascii=False)))
    negatives = [
        lambda: (R.choice(BANKS)[1], f"{R.randint(100000, 999999)} is your OTP for txn of Rs {fmt(amt(), 0)} at {R.choice(MERCHANTS)}. Valid for 5 mins. Do not share."),
        lambda: ("VK-MYNTRA-P", f"FLAT {R.choice([40, 50, 70])}% OFF! Sale ends tonight. Shop now."),
        lambda: ("AD-BLUDRT", f"Your shipment AWB{R.randint(10**9, 10**10)} is out for delivery."),
        lambda: (R.choice(BANKS)[1], f"Pre-approved personal loan of Rs {R.randint(1, 9)},00,000 at 10.5%. Apply now!"),
    ]
    for _ in range(n // 4):
        s, b = R.choice(negatives)()
        out.append(chat(extraction_prompt(s, b), json.dumps({"financial": False})))
    return out


def query_examples(n):
    cats = ["Food & Dining", "Groceries", "Shopping", "Travel", "Fuel", "Rent", "Salary", "Bills & Utilities"]
    periods = ["last month", "this month", "this year", "last week", "diwali week", "last 30 days", "october", "march 2026"]
    t = [
        (lambda m, c, p: (f"how much have I blown on {m} {p}", {"intent": "sum", "merchant": m, "period": p})),
        (lambda m, c, p: (f"what's my total {c.lower()} bill for {p}", {"intent": "sum", "category": c, "period": p})),
        (lambda m, c, p: (f"how often did I use {m} {p}", {"intent": "count", "merchant": m, "period": p})),
        (lambda m, c, p: (f"where does most of my money go {p}", {"intent": "top_categories", "period": p})),
        (lambda m, c, p: (f"am I spending more on {c.lower()} {p} compared to before", {"intent": "compare", "category": c, "period": p, "comparePeriod": "last month"})),
        (lambda m, c, p: (f"is a {R.randint(5, 150)}k {R.choice(['bike', 'phone', 'trip', 'TV'])} doable by {R.choice(['march', 'june', 'next month'])}", None)),
        (lambda m, c, p: (f"list my {m} orders {p}", {"intent": "list", "merchant": m, "period": p})),
        (lambda m, c, p: (f"biggest expenses {p}", {"intent": "largest", "period": p})),
        (lambda m, c, p: (f"what was my most expensive {c.lower()} payment {p}", {"intent": "largest", "category": c, "period": p})),
        (lambda m, c, p: (f"on average how much do I spend at {m} {p}", {"intent": "average", "merchant": m, "period": p})),
        (lambda m, c, p: (f"which shops took the most money {p}", {"intent": "top_merchants", "period": p})),
        (lambda m, c, p: (f"top {R.randint(3, 5)} places I spent at {p}", None)),
        (lambda m, c, p: (R.choice(["how much money do I have", "what's my bank balance", "total balance across accounts"]), {"intent": "balance"})),
        (lambda m, c, p: (R.choice(["what am I subscribed to", "list my recurring payments", "show my subscriptions"]), {"intent": "subscriptions"})),
        (lambda m, c, p: (R.choice(["did any subscription get more expensive", "which bills went up"]), {"intent": "price_increases"})),
        (lambda m, c, p: (f"how much did I receive {p}", {"intent": "sum", "direction": "credit", "period": p})),
        (lambda m, c, p: (f"{m} {p}", {"intent": "sum", "merchant": m, "period": p})),
    ]
    out = []
    for _ in range(n):
        m = R.choice(MERCHANTS).title(); c = R.choice(cats); p = R.choice(periods)
        q, plan = R.choice(t)(m, c, p)
        if plan is None and q.startswith("top "):
            plan = {"intent": "top_merchants", "period": p, "limit": int(q.split()[1])}
        elif plan is None:
            k = int(q.split(" a ")[1].split("k")[0]); when = q.rsplit(" by ", 1)[1]
            plan = {"intent": "afford", "amountRupees": k * 1000, "period": when}
        out.append(chat(query_prompt(q), json.dumps(plan, ensure_ascii=False)))
    return out


def main():
    ap = argparse.ArgumentParser(); ap.add_argument("--out", default="out/data"); ap.add_argument("--n", type=int, default=12000)
    a = ap.parse_args()
    data = extraction_examples(a.n) + query_examples(a.n // 4)
    R.shuffle(data)
    d = Path(a.out); d.mkdir(parents=True, exist_ok=True)
    k1, k2 = int(len(data) * 0.9), int(len(data) * 0.95)
    for name, part in [("train", data[:k1]), ("val", data[k1:k2]), ("test", data[k2:])]:
        with open(d / f"{name}.jsonl", "w") as f:
            for ex in part: f.write(json.dumps(ex, ensure_ascii=False) + "\n")
    print({k: n for k, n in [("train", k1), ("val", k2 - k1), ("test", len(data) - k2)]})


if __name__ == "__main__":
    main()
