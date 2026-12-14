"""Ask a running SheetSmith a fixed set of questions and score the answers.

The workbook is generated here from a fixed seed and the right answers are computed from the same
rows, so nothing in the set was written down by hand.

    pip install openpyxl
    python chat_eval.py http://localhost:8080 admin PASSWORD [out.json]
"""
import io, json, random, re, sys, time, urllib.error, urllib.request, uuid
from collections import defaultdict

import openpyxl

BASE, USER, PASSWORD = sys.argv[1:4]
OUT = sys.argv[4] if len(sys.argv) > 4 else None

random.seed(7)
REGIONS = ["North", "South", "East", "West"]
PRODUCTS = ["Widget", "Gadget", "Bracket", "Flange", "Coupler", "Spindle"]
REPS = ["Avery", "Blake", "Casey", "Devon", "Emery", "Flynn", "Gray", "Harper"]
rows = []
for i in range(300):
    qty, price = random.randint(1, 40), random.choice([4.5, 12.0, 19.9, 33.0, 75.0])
    rows.append({"id": 1000 + i, "region": random.choice(REGIONS), "product": random.choice(PRODUCTS),
                 "rep": random.choice(REPS), "qty": qty, "price": price, "total": round(qty * price, 2),
                 "status": random.choice(["paid", "paid", "paid", "open", "refunded"])})
TARGETS = {"North": 20000, "South": 30000, "East": 15000, "West": 40000}

book = openpyxl.Workbook()
sales = book.active
sales.title = "Sales"
sales.append(["Order ID", "Region", "Product", "Rep", "Qty", "Unit price", "Total", "Status"])
for r in rows:
    sales.append(list(r.values()))
targets = book.create_sheet("Targets")
targets.append(["Region", "Target"])
for region, target in TARGETS.items():
    targets.append([region, target])
buffer = io.BytesIO()
book.save(buffer)


def total_by(key, source=rows, value="total"):
    sums = defaultdict(float)
    for r in source:
        sums[r[key]] += r[value]
    return sums


def top(sums):
    return max(sums, key=sums.get)


paid = [r for r in rows if r["status"] == "paid"]
by_region = total_by("region")
averages = {p: v / sum(1 for r in rows if r["product"] == p) for p, v in total_by("product").items()}
big = max(rows, key=lambda r: r["total"])
# (question, the strings or numbers a right answer must contain)
CASES = [
    ("What is the sum of the Total column on Sales?", [round(sum(r["total"] for r in rows), 2)]),
    ("How many orders have status refunded?", [sum(r["status"] == "refunded" for r in rows)]),
    ("Which region has the highest total sales?", [top(by_region)]),
    ("Which sales rep sold the largest quantity in units?", [top(total_by("rep", value="qty"))]),
    ("Which product has the highest average order total?", [top(averages)]),
    ("Among paid orders only, which region has the highest total?", [top(total_by("region", paid))]),
    ("What is the total of Widget orders in the East region?",
     [round(sum(r["total"] for r in rows if r["product"] == "Widget" and r["region"] == "East"), 2)]),
    ("How many different reps sold a Flange?", [len({r["rep"] for r in rows if r["product"] == "Flange"})]),
    ("What is the Order ID of the single largest order?", [big["id"]]),
    ("Compare Sales with Targets: which region is furthest above or closest to its target, by actual minus target?",
     [max(TARGETS, key=lambda g: by_region[g] - TARGETS[g])]),
    ("How many orders have a Total over 1000?", [sum(r["total"] > 1000 for r in rows)]),
    ("What are the top 3 products by total sales, in order?",
     sorted(total_by("product"), key=total_by("product").get, reverse=True)[:3]),
]

token = None


def call(path, body=None, raw=None, content_type="application/json"):
    data = raw if raw is not None else json.dumps(body).encode()
    headers = {"Content-Type": content_type}
    if token:
        headers["Authorization"] = "Bearer " + token
    with urllib.request.urlopen(urllib.request.Request(BASE + path, data, headers), timeout=900) as response:
        return json.loads(response.read())


def contains(answer, expected):
    text = answer.replace(",", "").lower()
    if isinstance(expected, str):
        return expected.lower() in text
    return any(abs(float(n) - expected) < 0.51 for n in re.findall(r"\d+(?:\.\d+)?", text))


token = call("/api/auth/login", {"name": USER, "password": PASSWORD})["accessToken"]
results = []
for question, expected in CASES:
    boundary = uuid.uuid4().hex
    upload = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"sales.xlsx\"\r\n\r\n"
              ).encode() + buffer.getvalue() + f"\r\n--{boundary}--\r\n".encode()
    started = time.time()
    try:
        session = call("/api/chat/sessions", raw=upload, content_type="multipart/form-data; boundary=" + boundary)
        started = time.time()
        message = call(f"/api/chat/sessions/{session['sessionId']}/messages", {"text": question})["message"]
        answer, tools = message["content"], [s["tool"] for s in message["steps"]]
    except urllib.error.HTTPError as error:
        answer, tools = f"HTTP {error.code}: {error.read().decode()[:200]}", []
    ok = not answer.startswith("HTTP ") and all(contains(answer, e) for e in expected)
    results.append({"question": question, "expected": expected, "answer": answer, "tools": tools,
                    "ok": ok, "seconds": round(time.time() - started, 1)})
    print(f"{'PASS' if ok else 'FAIL'} {results[-1]['seconds']:>6}s {tools} {question[:60]}", flush=True)

passed = sum(r["ok"] for r in results)
print(f"passed {passed}/{len(results)}, {sum(r['seconds'] for r in results):.0f}s")
if OUT:
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump(results, f, indent=1, ensure_ascii=False)
