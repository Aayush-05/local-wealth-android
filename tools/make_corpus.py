"""Builds a realistic 3-month SMS corpus for testing LW on an emulator (debug builds only).
Usage: python3 tools/make_corpus.py > corpus.txt"""
import datetime as dt, random
random.seed(7)
IST = dt.timezone(dt.timedelta(hours=5, minutes=30))
today = dt.datetime.now(IST).replace(hour=0, minute=0, second=0, microsecond=0)
start = today - dt.timedelta(days=95)
out = []
bal = 64_250.00
def ms(d): return int(d.timestamp() * 1000)
def emit(d, sender, body): out.append(f"{ms(d)}|{sender}|" + body.replace("\n", "\\n"))
def fmt(x): return f"{x:,.2f}"
ref = 512000000000
d = start
while d <= today:
    day = d.day
    t = d + dt.timedelta(hours=random.randint(9, 21), minutes=random.randint(0, 59))
    ds = d.strftime("%d-%m-%y")
    if day == 1:
        bal += 92_500; ref += 17
        emit(t.replace(hour=10), "AX-HDFCBK", f"Update! INR {fmt(92500)} deposited in HDFC Bank A/c XX4521 on {d.strftime('%d-%b-%y').upper()} for NEFT Cr-ACME TECHNOLOGIES PVT LTD-SALARY. Avl bal INR {fmt(bal)}. Cheque deposits in A/C are subject to clearing")
    if day == 3:
        bal -= 22_000; ref += 3
        emit(t, "AX-HDFCBK", f"Sent Rs.22000.00\nFrom HDFC Bank A/C *4521\nTo RAMESH KUMAR\nOn {d.strftime('%d/%m/%y')}\nRef {ref}\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808")
    if day == 5:
        bal -= 649
        emit(t, "VM-HDFCBK", f"Rs.649.00 spent on HDFC Bank Card x9087 at NETFLIX.COM on {d.strftime('%Y-%m-%d')}:{t.strftime('%H:%M:%S')}. Not You? Call 18002586161")
    if day == 7:
        bal -= 12_400; ref += 1
        emit(t, "JD-ICICIT", f"ICICI Bank Acct XX812 debited for Rs 12,400.00 on {d.strftime('%d-%b-%y')}; HDFC LTD EMI credited. UPI:{ref}. Call 18002662 for dispute.")
    if day == 10:
        emit(t, "VM-HDFCBK", f"Your HDFC Bank Credit Card XX9087 statement is generated. Total Amt Due: Rs.18,742.00, Min Amt Due: Rs.940.00, Pay by {(d + dt.timedelta(days=18)).strftime('%d-%m-%Y')}.")
    if day == 20:
        bal -= 18_742; ref += 5
        emit(t, "AX-HDFCBK", f"Rs.18742.00 debited from A/c XX4521 on {ds} towards HDFC Bank Credit Card XX9087 payment. Avl bal Rs.{fmt(bal)}")
        emit(t + dt.timedelta(minutes=2), "VM-HDFCBK", f"Payment of Rs 18,742.00 received towards your HDFC Bank Credit Card XX9087 on {d.strftime('%d-%b-%Y')}. Thank you.")
    # everyday spends
    for _ in range(random.choice([0, 1, 1, 2])):
        m, lo, hi = random.choice([("Swiggy", 180, 650), ("ZOMATO", 200, 700), ("BLINKIT", 150, 1400), ("UBER INDIA", 120, 480), ("Starbucks", 280, 620), ("AMAZON PAY", 300, 3200), ("DMART", 900, 3500), ("Rapido", 60, 190)])
        amt = round(random.uniform(lo, hi)); ref += 1
        tt = t + dt.timedelta(minutes=random.randint(1, 200))
        if m in ("DMART", "AMAZON PAY", "Starbucks") and random.random() < 0.5:
            emit(tt, "VM-HDFCBK", f"Rs.{amt}.00 spent on HDFC Bank Card x9087 at {m} on {d.strftime('%Y-%m-%d')}:{tt.strftime('%H:%M:%S')}. Not You? Call 18002586161")
        else:
            bal -= amt
            emit(tt, "AX-HDFCBK", f"Sent Rs.{amt}.00\nFrom HDFC Bank A/C *4521\nTo {m}\nOn {d.strftime('%d/%m/%y')}\nRef {ref}\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808")
    if day == 15 and d.month % 2 == 0:
        bal -= 3_000
        emit(t, "AX-HDFCBK", f"Rs.3000.00 withdrawn at ATM S1AW1234 from A/c XX4521 on {ds}. Avl bal Rs.{fmt(bal)}")
    d += dt.timedelta(days=1)
# a failed payment that gets refunded, and noise
f = today - dt.timedelta(days=6)
emit(f.replace(hour=13), "AX-HDFCBK", f"Your UPI transaction of Rs.1,250.00 to IRCTC on {f.strftime('%d-%m-%y')} has failed. Amount debited, if any, will be refunded within 5 working days.")
emit((f + dt.timedelta(days=2)).replace(hour=11), "AX-HDFCBK", f"Refund of Rs.1,250.00 for failed UPI txn to IRCTC credited to A/c XX4521 on {(f + dt.timedelta(days=2)).strftime('%d-%m-%y')}.")
emit(today.replace(hour=9), "AX-HDFCBK", "123456 is your OTP for txn of Rs 500.00 at AMAZON. Valid for 5 mins. Do not share with anyone.")
emit(today.replace(hour=9, minute=30), "VK-MYNTRA-P", "FLAT 70% OFF! Biggest sale of the year starts now. Shop: myntra.com")
print("\n".join(sorted(out)))
