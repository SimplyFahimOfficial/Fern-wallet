#!/usr/bin/env python3
"""Writes scripts/logos/bank_logo_audit.tsv: one row per financial entry of the logo registry, saying what artwork it
has and what was checked about its owner's terms. Run from the repository root; the checked-in TSV is its output.

Every checked entry names the page that was read. An entry nobody read a page for is `not-audited`: a pictogram
because no grant is known, which is not a finding about the owner. Simple Icons data (CC0) is a source of artwork,
never of permission: a trademark is the owner's whatever the licence of the drawing.
"""
import re
import sys

ROOT = "shared/ui/core/src/main/java/com/fernwallet/ui/logo/"
OUT = "scripts/logos/bank_logo_audit.tsv"

# Bundled before this audit (Simple Icons 16.36.0, one colour, tinted): kept, owner grant not verified.
GLYPHS = ["hdfcbank", "icicibank", "axisbank", "fi", "googlepay", "phonepe", "paytm", "zerodha", "visa",
          "americanexpress", "dinersclub", "chase", "bankofamerica", "cashapp", "bitcoin", "ethereum"]

# Owner terms read in full for the passage that decides it.
FORBIDS = {
    "upi": ("NPCI BHIM UPI brand guidelines (2024-09-25)", "https://www.bhimupi.org.in/files/bhim/BHIM-UPI-Guidelines.pdf",
            "reproducing any part of the mnemonics or artwork needs written permission"),
    "bhim": ("NPCI BHIM UPI brand guidelines (2024-09-25)", "https://www.bhimupi.org.in/files/bhim/BHIM-UPI-Guidelines.pdf",
             "reproducing any part of the mnemonics or artwork needs written permission"),
    "rupay": ("NPCI RuPay brand mark guidelines (cites the same rule; PDF not retrievable here)",
              "https://www.nipl.com/uploads/Ru_Pay_Brand_Guidelines_2f748bc963.pdf",
              "same NPCI rule as UPI and BHIM; the RuPay PDF itself returned 403, so this row rests on NPCI's shared rule"),
    "pix": ("Banco Central do Brasil, Manual de Uso da Marca Pix v1.6 (2025-05-14)",
            "https://www.bcb.gov.br/content/estabilidadefinanceira/pix/Regulamento_Pix/I_manual_uso_marca_pix.pdf",
            "the owner may license the mark to Pix participants only (temporary, non-exclusive, non-transferable); an app that is not a participant has no licence"),
    "coinbase": ("Coinbase press page", "https://www.coinbase.com/en-gb/press",
                 "the page's terms bar using Coinbase marks for personal or commercial use"),
    "wise": ("Wise Intellectual Property page", "https://wise.com/help/articles/79CxCv9Qj1r7mDPJuIwUA3/wise-intellectual-property",
             "branding is Wise's exclusive property; any use not specifically permitted is prohibited, and nothing permits an app to show it"),
}
# A press kit offers the logo to the press and says nothing about other use: no grant.
PRESS_KIT = {
    "rblbank": ("RBL Bank media kit", "https://www.rblbank.com/media-kit"),
    "slice": ("slice press page", "https://www.sliceit.com/press"),
}
# Homepage scanned for a brand or logo-use page: none linked (a scan of links, not a reading of the site's terms).
NO_PAGE = ["sbi", "kotak", "pnb", "bankofbaroda", "canara", "federal", "indusind", "indianbank", "jupiter", "onecard", "cred",
           "wellsfargo", "citi", "hsbc", "barclays", "lloyds", "natwest", "santander", "ing", "deutschebank", "dbsbank",
           "rbc", "td", "commbank", "nubank", "monzo", "klarna", "amazonpay"]
UNREACHABLE = ["idfcfirst", "aubank", "yesbank", "unionbank", "bnpparibas", "ubs", "itau", "revolut", "paypal", "mastercard"]
# Listed by Simple Icons (CC0 data) under the same name; no owner grant was read.
SIMPLE_ICONS = ["wazirx", "wellsfargo", "discover", "zelle", "robinhood", "barclays", "monzo", "starling", "n26",
                "commerzbank", "sparkasse", "bunq", "adyen", "fineco", "caixabank", "klarna", "bit", "fawry", "alipay", "jcb",
                "boost", "afterpay", "nubank", "picpay", "mercadopago", "neon", "mastercard", "paypal", "applepay", "wise",
                "hsbc", "venmo", "revolut", "deutschebank", "coinbase", "pix"]


def entries():
    rows = []
    for line in open(ROOT + "BankTable.kt"):
        cells = line.strip().split("|")
        if len(cells) == 6 and re.fullmatch(r"[a-z0-9]+", cells[0]):
            rows.append((cells[0], cells[1], cells[3]))
    text = open(ROOT + "LogoCatalog.kt").read()
    country = {}
    origin = re.search(r'BrandOriginTable = """(.*?)"""', open(ROOT + "BankCatalog.kt").read(), re.S).group(1)
    for line in origin.strip().splitlines():
        i, c, _ = line.split("|")
        country[i] = "" if c == "-" else c
    brand = [(m.group(1), m.group(2), country.get(m.group(1), "")) for m in
             re.finditer(r'id = "(\w+)",\s*name = "([^"]+)",\s*aliases = listOf\([^)]*\),\s*category = LogoCategory\.(?!Generic)', text)]
    return brand + rows


def main():
    out = ["# id\tname\tcountry\tartwork\tverdict\tchecked\tsource"]
    for i, name, country in entries():
        if i in GLYPHS:
            verdict, checked, source = ("glyph-existing", "Simple Icons 16.36.0 lists no guidelines or licence for the brand; "
                                        "no owner grant verified; unchanged by this audit", "LOGO_LICENSES.md")
            art = "glyph"
        elif i in FORBIDS:
            (source_name, url, why) = FORBIDS[i]
            art, verdict, checked, source = "pictogram", "owner-forbids", f"{source_name}: {why}", url
        elif i in PRESS_KIT:
            art, verdict = "pictogram", "press-kit-no-grant"
            checked, source = f"{PRESS_KIT[i][0]} offers the logo to the press and states no terms for any other use", PRESS_KIT[i][1]
        elif i in SIMPLE_ICONS:
            art, verdict, checked, source = ("pictogram", "simple-icons-no-grant",
                                             "listed by Simple Icons (CC0 drawing); the owner's grant was not read", "https://simpleicons.org")
        elif i in NO_PAGE:
            art, verdict, checked, source = ("pictogram", "no-brand-page-found",
                                             "owner homepage scanned: no brand or logo-use page linked", "")
        elif i in UNREACHABLE:
            art, verdict, checked, source = ("pictogram", "owner-page-unreachable",
                                             "owner site refused or did not answer the scan; unverified", "")
        else:
            art, verdict, checked, source = "pictogram", "not-audited", "no owner source was read for this entry", ""
        out.append("\t".join([i, name, country, art, verdict, checked, source]))
    open(OUT, "w").write("\n".join(out) + "\n")
    print(len(out) - 1, "rows", file=sys.stderr)


main()
