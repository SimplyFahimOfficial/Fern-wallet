"""
ICO-02, ICO-04: the icon picker's artwork and catalogue come only from scripts/icons/picker_icons.tsv (and
picker_fern_icons.tsv), one row per ID, each with the verdict that lets it ship (or the reason a pictogram stands in
for a logo). A hand-edited or pasted file, generated text, a logo without its evidence, an icon without a category or
a catalogue that drifted from the table fails here.
"""
import csv
import hashlib
import importlib.util
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
DRAWABLES = ROOT / "shared/ui/core/src/main/res/drawable"
TSV = ROOT / "scripts/icons/picker_icons.tsv"
FERN_TSV = ROOT / "scripts/icons/picker_fern_icons.tsv"
LICENSES = (ROOT / "ICON_LICENSES.md").read_text(encoding="utf-8")
PINNED = ROOT / "docs/compat/icon-ids.txt"
MANIFEST = ROOT / "scripts/icons/picker_icons.sha256"
LABEL_STRINGS = ROOT / "temp/legacy-code/src/main/java/com/fernwallet/wallet/ui/theme/modal/IconLabelStrings.kt"
STRINGS = ROOT / "shared/ui/core/src/main/res/values/strings.xml"
CATALOG = ROOT / "temp/legacy-code/src/main/java/com/fernwallet/wallet/ui/theme/modal/IconCatalog.kt"
ATTRIBUTIONS = ROOT / "feature/attributions/src/main/java/com/fernwallet/attributions/AttributionsProvider.kt"
GENERATOR = ROOT / "scripts/icons/replace_picker_icons.py"

NOTES = {
    "simpleicons": "Simple Icons 16.36.0 '{name}', CC0-1.0; trademark of its owner",
    "tabler": "Tabler Icons 3.60.0 '{name}', MIT",
    "cryptoicons": "cryptocurrency-icons 0.18.1 black/{name}.svg, CC0-1.0; trademark of its owner",
}
VERDICTS = {"generic", "licensed", "fallback"}
# The picker's sections, in order: the product's own list of categories.
CATEGORIES = [
    ("banking", "Banking & Payments"), ("income", "Income & Expenses"), ("savings", "Savings & Investments"),
    ("loans", "Loans & Insurance"), ("food", "Food & Groceries"), ("shopping", "Shopping"),
    ("transport", "Transport & Vehicles"), ("travel", "Travel"), ("home", "Home & Utilities"),
    ("health", "Health & Fitness"), ("education", "Education"), ("entertainment", "Entertainment & Gaming"),
    ("subscriptions", "Subscriptions & Services"), ("business", "Business & Technology"),
    ("family", "Family & Pets"), ("gifts", "Gifts & Donations"), ("brands", "Brands & Apps"),
    ("crypto", "Cryptocurrency"), ("others", "Others"),
]
# A brand or coin on a plain pictogram or character: not an owner-supplied logo.
GENERIC_BRAND_ROWS = {"brands_triangle", "crypto_bitcoin", "crypto_litecoin"}
COLUMNS = ["id", "category", "source", "name", "verdict", "label", "aliases", "evidence"]


# Shared with IconSearchTest (Kotlin): the generator and the picker must normalize alike.
NORMALIZATION_EXAMPLES = [
    ("Caf\u00e9 \u2013 Bar & Grill", "cafe bar grill"),
    ("\u0141\u00d3D\u0179", "lodz"),
    ("Stra\u00dfe", "strasse"),
    ("\uff26\uff4f\uff4f\uff44 \ufb01nance", "food finance"),
    ("\u041c\u043e\u0441\u043a\u0432\u0430 \u0411\u0410\u041d\u041a", "\u043c\u043e\u0441\u043a\u0432\u0430 \u0431\u0430\u043d\u043a"),
    ("\u0401\u043b\u043a\u0430", "\u0451\u043b\u043a\u0430"),
    ("\u092c\u0948\u0902\u0915 \u0928\u0915\u0926", "\u092c\u0948\u0902\u0915 \u0928\u0915\u0926"),
    ("\u0628\u0646\u0643\u064c", "\u0628\u0646\u0643\u064c"),
    ("\u9280\u884c\u30fb\u73fe\u91d1", "\u9280\u884c \u73fe\u91d1"),
    ("\u0e18\u0e19\u0e32\u0e04\u0e32\u0e23", "\u0e18\u0e19\u0e32\u0e04\u0e32\u0e23"),
    ("  UPI/QR  ", "upi qr"),
]


def load_generator():
    spec = importlib.util.spec_from_file_location("replace_picker_icons", GENERATOR)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class Row:
    def __init__(self, cols):
        cols = cols + [""] * (len(COLUMNS) - len(cols))
        for key, value in zip(COLUMNS, cols):
            setattr(self, key, value)

    @property
    def brand(self):
        return self.id.startswith(("brands_", "crypto_"))


def read(path):
    with path.open(encoding="utf-8") as f:
        return [r for r in csv.reader(f, delimiter="\t", quoting=csv.QUOTE_NONE) if r and not r[0].startswith("#")]


def rows():
    return [Row(r) for r in read(TSV)]


def fern_rows():
    return read(FERN_TSV)  # id, category, label, aliases


def pinned_ids():
    return {line.strip() for line in PINNED.read_text(encoding="utf-8").splitlines()
            if line.strip().startswith("ic_vue_")}


def catalog_entries():
    """(id, category index, label, names, aliases) of every IconEntry in the generated Kotlin file."""
    text = CATALOG.read_text(encoding="utf-8")
    return [(i, int(c), label, n, a) for i, c, label, n, a in
            re.findall(r'IconEntry\("([^"]*)", (\d+), "([^"]*)", "([^"]*)", "([^"]*)"\)', text)]


class PickerIconSourcesTest(unittest.TestCase):
    def test_one_row_per_stored_id(self):
        ids = [f"ic_vue_{r.id}" for r in rows()]
        self.assertEqual(len(ids), len(set(ids)))
        self.assertEqual(set(ids), pinned_ids())

    def test_every_row_has_a_known_source_verdict_and_category(self):
        keys = [k for k, _ in CATEGORIES]
        for r in rows():
            with self.subTest(r.id):
                self.assertIn(r.source, NOTES)  # no generated text: no letter or ticker marks
                self.assertIn(r.verdict, VERDICTS)
                self.assertIn(r.category, keys)
                self.assertTrue(r.label.strip())

    def test_no_two_rows_share_one_artwork(self):
        artwork = [(r.source, r.name) for r in rows()]
        self.assertEqual(sorted(a for a in set(artwork) if artwork.count(a) > 1), [])

    def test_a_new_icon_is_named_for_its_tabler_icon(self):
        for r in rows():
            if r.id.startswith("tabler_"):
                with self.subTest(r.id):
                    self.assertEqual((r.source, r.verdict), ("tabler", "generic"))
                    self.assertEqual(r.id, "tabler_" + r.name.replace("-", "_"))

    def test_every_file_is_the_generated_artwork_of_its_row(self):
        for r in rows():
            text = (DRAWABLES / f"ic_vue_{r.id}.xml").read_text(encoding="utf-8")
            with self.subTest(r.id):
                self.assertIn(NOTES[r.source].format(name=r.name), text)
                if r.source == "simpleicons":
                    self.assertEqual(text.count("<path"), 1)
                self.assertNotRegex(text, r"(?i)letter mark|ticker mark|open sans")
                self.assertIn('android:viewportWidth="24"', text)
                self.assertNotIn("292D32", text.upper())  # the Iconsax line colour
                if r.source == "tabler":
                    # Tabler's own style: stroked outlines, width 2, round caps and joins.
                    self.assertIn('android:strokeWidth="2"', text)
                    self.assertIn('android:strokeLineCap="round"', text)
                    self.assertIn('android:strokeLineJoin="round"', text)
                else:
                    self.assertNotIn("strokeColor", text)
                    self.assertEqual(re.findall(r'android:fillColor="([^"]+)"', text), ["#FF000000"] * text.count("<path"))

    def test_every_file_is_byte_for_byte_what_the_generator_wrote(self):
        # A hand edit (or other artwork pasted under the same header) changes the hash. Regenerate instead.
        expected = dict(reversed(line.split("  ")) for line in MANIFEST.read_text(encoding="utf-8").splitlines()
                        if line and not line.startswith("#"))
        self.assertEqual(set(expected), {f"ic_vue_{r.id}.xml" for r in rows()})
        for name, digest in expected.items():
            with self.subTest(name):
                self.assertEqual(hashlib.sha256((DRAWABLES / name).read_bytes()).hexdigest(), digest)

    def test_a_logo_glyph_is_bundled_only_where_the_owner_licenses_it(self):
        glyphs = {r.id: r.name for r in rows() if r.source in ("cryptoicons", "simpleicons")}
        self.assertEqual(glyphs, {"brands_html3": "css", "crypto_ethereum_classic": "etc"})
        for r in rows():
            if r.source in ("cryptoicons", "simpleicons"):
                with self.subTest(r.id):
                    self.assertEqual(r.verdict, "licensed")

    def test_each_licensed_logo_is_the_artwork_its_evidence_is_about(self):
        # The evidence has to describe the logo that is drawn, not a newer or different one of the same name.
        expected = {
            "brands_android": ("tabler", "brand-android", "developer.android.com"),
            "brands_html3": ("simpleicons", "css", "CSS-Next/logo.css"),
            "brands_html5": ("tabler", "brand-html5", "w3.org/html/logo"),
            "brands_js": ("tabler", "brand-javascript", "voodootikigod/logo.js"),
            "crypto_ethereum_classic": ("cryptoicons", "etc", "ethereumclassic/Media_Kit"),
        }
        licensed = {r.id: r for r in rows() if r.verdict == "licensed"}
        self.assertEqual(set(licensed), set(expected))
        for id_, (source, name, evidence) in expected.items():
            with self.subTest(id_):
                self.assertEqual((licensed[id_].source, licensed[id_].name), (source, name))
                self.assertIn(evidence, licensed[id_].evidence)
        # CSS-Next's logo is not Tabler's CSS3 shield.
        self.assertNotIn("brand-css3", {r.name for r in rows()})
        self.assertIn("css.svg", licensed["brands_html3"].evidence)

    def test_a_community_use_notice_without_a_modification_grant_is_not_a_licence(self):
        graph = next(r for r in rows() if r.id == "crypto_graph")
        self.assertEqual((graph.source, graph.verdict), ("tabler", "fallback"))
        self.assertIn("thegraph.com/brand", graph.evidence)

    def test_a_logo_whose_owner_forbids_recolouring_or_outlining_is_not_bundled(self):
        # Every icon is tinted with a theme or category colour and drawn as an outline, so such a logo can't be
        # shown as its owner asks.
        for r in rows():
            if re.search(r"(?i)recolor|outline the logo|apply color", r.evidence):
                with self.subTest(r.id):
                    self.assertEqual(r.verdict, "fallback")

    def test_a_logo_that_needs_a_licence_grant_has_one(self):
        for r in rows():
            if r.brand and r.source == "tabler" and r.verdict not in ("fallback", "licensed"):
                with self.subTest(r.id):
                    self.assertIn(r.id, GENERIC_BRAND_ROWS)  # a plain triangle, a currency sign, a letter
            if r.verdict == "licensed":
                with self.subTest(r.id):
                    self.assertTrue(r.brand)
                    self.assertRegex(r.evidence, r"https?://")

    def test_the_logos_that_ship_are_exactly_those_whose_owners_license_them(self):
        licensed = {r.id for r in rows() if r.verdict == "licensed"}
        self.assertEqual(licensed, {"brands_android", "brands_html3", "brands_html5", "brands_js",
                                    "crypto_ethereum_classic"})

    def test_every_fallback_states_its_reason(self):
        for r in rows():
            if r.verdict == "fallback":
                with self.subTest(r.id):
                    self.assertGreaterEqual(len(r.evidence), 20)
                    self.assertTrue(r.brand)

    def test_a_licensed_logo_rests_on_a_grant_and_a_missing_licence_is_never_permission(self):
        grant = load_generator().GRANT
        for r in rows():
            with self.subTest(r.id):
                self.assertNotRegex(r.evidence, r"(?i)unrestricted|no restriction|nothing forbids")
                if r.verdict == "licensed":
                    self.assertRegex(r.evidence, r"https?://")
                    self.assertRegex(r.evidence, grant)

    def test_every_fallback_names_the_page_it_checked_or_says_why_there_is_none(self):
        for r in rows():
            if r.verdict == "fallback":
                with self.subTest(r.id):
                    self.assertRegex(r.evidence, r"https?://|\bno\b")

    def test_the_generator_refuses_a_logo_without_a_grant(self):
        generator = load_generator()
        base = dict(id="crypto_x", category="crypto", source="cryptoicons", name="x", verdict="licensed", label="X",
                    aliases="", evidence="https://example.org/brand has no restrictions recorded")
        for change in (dict(verdict="unrestricted"), dict(), dict(source="tabler", verdict="generic", evidence=""),
                       dict(evidence="no grant, https://example.org"), dict(verdict="fallback", evidence="x")):
            with self.subTest(change), self.assertRaises(SystemExit):
                generator.check_row({**base, **change})
        generator.check_row({**base, "evidence": "https://example.org/license (CC BY 4.0)"})

    def test_search_normalization_keeps_scripts_and_drops_latin_accents(self):
        normalize = load_generator().normalize
        for text, expected in NORMALIZATION_EXAMPLES:
            with self.subTest(text):
                self.assertEqual(normalize(text), expected)

    def test_the_credits_the_licences_require_are_in_the_app_and_the_licence_file(self):
        # The licence file wraps lines and the Kotlin string is concatenated over lines: compare the text.
        licenses = re.sub(r"\s+", " ", LICENSES)
        attributions = re.sub(r'"\s*\+\s*"', "", ATTRIBUTIONS.read_text(encoding="utf-8"))
        robot = ("The Android robot is reproduced or modified from work created and shared by Google and used "
                 "according to terms described in the Creative Commons 3.0 Attribution License.")
        self.assertIn(robot, licenses)
        self.assertIn(robot, attributions)
        self.assertIn("HTML5 logo", attributions)
        self.assertIn("W3C", attributions)
        self.assertIn("Christopher Williams", attributions)
        self.assertIn("Christopher Williams", licenses)
        # MIT: the permission notice travels with the artwork (the JavaScript logo and Tabler Icons).
        for holder in ("Copyright (c) 2011 Christopher Williams", "Copyright (c) 2020-2026 Pawe\u0142 Kuna"):
            self.assertIn(holder, licenses)
        self.assertIn("Ethereum Classic logo (CC BY 4.0)", attributions)
        self.assertNotIn("The Graph logo", attributions)
        self.assertIn("Creative Commons Attribution 4.0", licenses)
        self.assertIn("Tabler Icons", attributions)
        self.assertIn("Pawe\u0142 Kuna", attributions)
        self.assertEqual(licenses.count("Permission is hereby granted, free of charge, to any person obtaining a copy"), 2)
        self.assertIn("The above copyright notice and this permission notice shall be included in all copies", licenses)

    def test_every_file_is_listed_with_its_licence_and_check(self):
        for r in rows():
            self.assertRegex(LICENSES, rf"\| `ic_vue_{r.id}` \| .+ \| (MIT|CC0-1\.0[^|]*) \| .+ \|")


class PickerCatalogueTest(unittest.TestCase):
    def test_the_picker_offers_the_categories_the_product_lists_in_that_order(self):
        titles = re.findall(r'IconCategory\("([^"]+)"', CATALOG.read_text(encoding="utf-8"))
        self.assertEqual(titles, [t for _, t in CATEGORIES])

    def test_every_icon_is_in_the_catalogue_once_under_its_category(self):
        keys = [k for k, _ in CATEGORIES]
        expected = {f"ic_vue_{r.id}": keys.index(r.category) for r in rows()}
        expected.update({f[0]: keys.index(f[1]) for f in fern_rows()})
        found = [(i, c) for i, c, *_ in catalog_entries()]
        self.assertEqual(len(found), len(set(i for i, _ in found)), "an ID is listed twice")
        self.assertEqual(dict(found), expected)

    def test_every_category_has_icons_and_none_is_a_dumping_ground(self):
        count = {}
        for _, c, *_ in catalog_entries():
            count[c] = count.get(c, 0) + 1
        self.assertEqual(sorted(count), list(range(len(CATEGORIES))))
        # "Others" is for what fits nowhere else, not the biggest section.
        self.assertLess(count[len(CATEGORIES) - 1], max(count.values()))

    def test_the_fern_icons_of_the_first_section_still_resolve(self):
        for id_, category, label, *_ in fern_rows():
            with self.subTest(id_):
                self.assertIn(category, [k for k, _ in CATEGORIES])
                self.assertTrue((DRAWABLES / f"ic_custom_{id_}_s.xml").exists())

    def test_search_text_is_normalized_and_names_every_icon(self):
        for i, _, label, names, aliases in catalog_entries():
            with self.subTest(i):
                for text in (names, aliases):
                    self.assertEqual(text, re.sub(r"[^a-z0-9]+", " ", text).strip())
                self.assertTrue(names)
                for word in re.sub(r"[^a-z0-9]+", " ", label.lower()).split():
                    self.assertIn(word, names.split())

    def test_the_localized_labels_name_real_icons_and_real_strings(self):
        text = LABEL_STRINGS.read_text(encoding="utf-8")
        ids = {i for i, *_ in catalog_entries()}
        strings = set(re.findall(r'<string name="([a-z_0-9]+)"', STRINGS.read_text(encoding="utf-8")))
        keys = re.findall(r'^\s+"([a-z0-9_]+)" to R\.string\.', text, re.M)
        self.assertGreater(len(keys), 20)
        self.assertEqual(sorted(set(keys) - ids), [], "a localized label names an icon the picker does not have")
        used = set(re.findall(r"R\.string\.([a-z_0-9]+)", text))
        self.assertEqual(sorted(used - strings), [], "a localized label uses a string that does not exist")
        for res in ("bank", "cash", "groceries", "transport"):
            self.assertIn(res, used)

    def test_search_text_carries_the_synonyms_users_type(self):
        by_id = {i: (names + " " + aliases).split() for i, _, _, names, aliases in catalog_entries()}
        for icon, words in {
            "ic_vue_tabler_pizza": {"pizza", "food"},
            "ic_vue_money_wallet": {"wallet", "money"},
            "ic_vue_transport_gas": {"fuel", "petrol"},
            "ic_vue_transport_car": {"car", "taxi", "vehicle"},
            "ic_vue_crypto_bitcoin": {"btc", "bitcoin"},
            "ic_vue_brands_spotify": {"spotify", "music"},
            "restaurant": {"restaurant", "dining"},
        }.items():
            with self.subTest(icon):
                self.assertTrue(words <= set(by_id[icon]), words - set(by_id[icon]))


if __name__ == "__main__":
    unittest.main()
