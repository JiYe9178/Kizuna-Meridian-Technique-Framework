"""式型表：归类覆盖、合并 σ 和借用、改错归类成离群、结构检查、默认提示和生成文件。"""

from math import log
from pathlib import Path
import shutil
from statistics import median, pstdev
import subprocess
import sys
from tempfile import TemporaryDirectory
import tomllib
import unittest

SCRIPTS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(SCRIPTS))
from form_types import (assign, check_structure, default_hints, fit, load_table, outliers, type_hints,
                        value)
from technique_catalog import read_catalog
from technique_metrics import rows

TABLE = SCRIPTS / "tests/form_fixtures/form_types.toml"
HINTS = b'ai_hints { minimum_distance { value: 0 } maximum_distance { value: 3 } category_weight { value: 1 } }'


class FormTypesTest(unittest.TestCase):
    def setUp(self):
        # 夹具拷进标准目录布局，各用例在副本上改，不碰仓里的夹具。
        self.temp = TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.data = self.root / "shared/src/main/resources/data/sample"
        shutil.copytree(SCRIPTS / "tests/fixtures", self.data)
        self.table = self.root / "form_types.toml"
        shutil.copy(TABLE, self.table)

    def load(self):
        catalog = read_catalog(self.root)
        types, unclassified = load_table(self.table)
        forms = rows(catalog)
        owner, missing, problems = assign(forms, types, unclassified)
        return catalog, types, forms, owner, missing, problems

    def edit(self, name, old, new):
        path = self.data / name
        path.write_bytes(path.read_bytes().replace(old, new))

    def test_every_form_is_assigned_once(self):
        _, _, _, owner, missing, problems = self.load()
        self.assertEqual((len(owner), missing, problems), (10, [], []))
        text = self.table.read_text()
        self.table.write_text(text.replace('members = ["sample:candidate"]', 'members = ["sample:ghost"]'))
        _, _, _, _, missing, problems = self.load()
        self.assertEqual(missing, ["sample:candidate"])
        self.assertIn("式型表里的 sample:ghost 在目录里找不到", problems)
        self.table.write_text(text.replace('members = ["sample:candidate"]', 'members = ["sample:peer_0"]'))
        _, _, _, _, missing, problems = self.load()
        self.assertTrue(any("同时归在" in p for p in problems))

    def test_pooled_sigma_and_borrowed_center(self):
        # 两个够数的组合并估 σ；只有一式的抖刺借直刺的中心，并用同一个 σ 打分。
        _, types, forms, owner, _, _ = self.load()
        model = fit(forms, owner, types)
        groups = {"thrust": [], "cut": []}
        for r in forms:
            if owner[r.ident.split("@")[0]] in groups:
                groups[owner[r.ident.split("@")[0]]].append(value(r, "M"))
        residuals = [log(x / median(xs)) for xs in groups.values() for x in xs]
        centers, sigma, scores = model["M"]
        self.assertAlmostEqual(sigma, pstdev(residuals))
        self.assertAlmostEqual(centers["快兵", "thrust"][0], median(groups["thrust"]))
        borrowed = centers["快兵", "quiver"]
        self.assertEqual((borrowed[0], borrowed[1]), (centers["快兵", "thrust"][0], "样本不足，暂借直刺"))
        candidate = next(r for r in forms if r.ident == "sample:candidate@1")
        expected = log(value(candidate, "M") / borrowed[0]) / sigma
        self.assertAlmostEqual(scores["sample:candidate@1"], expected)

    def test_misclassified_form_becomes_outlier(self):
        # 斜劈一组的倍率抬到三倍；候选式（倍率 1）归进斜劈就成了该型的离群，归回原型就不是。
        for peer in ("peer_5", "peer_6", "peer_7", "peer_8"):
            path = self.data / "peers.txtpb"
            text = path.read_text()
            head, rest = text.split(f'id: "sample:{peer}"', 1)
            block, tail = rest.split("presentation", 1)
            old = block.split("value: ")[1].split(" ")[0]
            block = block.replace(f"value: {old} ", f"value: {float(old) * 3} ")
            path.write_text(f'{head}id: "sample:{peer}"{block}presentation{tail}')
        _, types, forms, owner, _, _ = self.load()
        before = outliers(forms, owner, fit(forms, owner, types), types)
        self.assertFalse([r for r in before if r[1] == "sample:candidate@1"])
        text = self.table.read_text()
        moved = text.replace('members = ["sample:candidate"]', "members = []")
        moved = moved.replace('"sample:peer_8"]', '"sample:peer_8", "sample:candidate"]')
        self.table.write_text(moved)
        _, types, forms, owner, _, _ = self.load()
        after = outliers(forms, owner, fit(forms, owner, types), types)
        rows_m = [r for r in after if r[1] == "sample:candidate@1" and r[4] == "M"]
        self.assertTrue(rows_m)
        self.assertEqual(rows_m[0][2], "斜劈")
        print("候选式改归斜劈后成为离群：", rows_m[0])

    def test_structure_check_lists_missing_hints(self):
        catalog = read_catalog(self.root)
        self.assertEqual(len(check_structure(catalog)), 10)
        self.edit("candidate.txtpb", b"presentation", HINTS + b" presentation")
        listed = check_structure(read_catalog(self.root))
        self.assertEqual(len(listed), 9)
        self.assertFalse(any("sample:candidate" in line for line in listed))
        self.edit("book.txtpb", b'"sample:book"', b'"meridian_piglin_sword:molten_sword"')
        self.assertEqual(check_structure(read_catalog(self.root)), [])

    def test_default_hints_common_part_and_proposal(self):
        catalog, types, _, _, _, _ = self.load()
        common, varies, missing, source = type_hints(catalog, types["cut"])
        self.assertEqual((source, common["maximum_distance"]), ("建议（成员都没有提示）", 2.4))
        self.edit("peers.txtpb", b'presentation { display_name: "\xe7\x9b\xb4\xe5\x88\xba peer_0" }',
                  HINTS + b' presentation { display_name: "x" }')
        self.edit("peers.txtpb", b'presentation { display_name: "\xe7\x9b\xb4\xe5\x88\xba peer_1" }',
                  HINTS.replace(b"value: 3", b"value: 2.5") + b' presentation { display_name: "y" }')
        catalog = read_catalog(self.root)
        common, varies, missing = default_hints(catalog, set(types["thrust"]["members"]))
        self.assertEqual(common, {"minimum_distance": "0", "category_weight": "1"})
        self.assertEqual(varies, {"maximum_distance": ["2.5", "3"]})
        self.assertEqual(missing, ["sample:peer_2", "sample:peer_3", "sample:peer_4"])

    def test_cli_report_and_generated_file(self):
        output = self.root / "defaults.toml"
        report = self.root / "report.md"
        before = (self.data / "candidate.txtpb").read_bytes()
        subprocess.run([sys.executable, "-B", str(SCRIPTS / "form_types.py"), "--root", str(self.root),
                        "--table", str(self.table), "--report", str(report), "--write", str(output)], check=True)
        self.assertEqual((self.data / "candidate.txtpb").read_bytes(), before)
        data = tomllib.loads(output.read_text())
        # 六个量加生成器拆时序、定距离要的三项。
        self.assertEqual(set(data["sigma"]), {"B", "C", "M", "T", "元价", "B/C", "起手", "冷却", "距离"})
        self.assertEqual(data["types"]["quiver"]["bands"]["快兵"]["M"]["source"], "样本不足，暂借直刺")
        self.assertEqual(data["types"]["cut"]["ai_hints"]["combat.target_shielding_weight"], 0.0001)
        self.assertIn("## 式型总表", report.read_text())
        self.table.write_text(self.table.read_text().replace('"单手快兵" = "直刺"', '"刀枪" = "直刺"', 1))
        failed = subprocess.run([sys.executable, "-B", str(SCRIPTS / "form_types.py"), "--root", str(self.root),
                                 "--table", str(self.table), "--report", "-"], capture_output=True, text=True)
        self.assertEqual(failed.returncode, 2)
        self.assertIn("兵器族不在族表里", failed.stderr)


if __name__ == "__main__":
    unittest.main()
