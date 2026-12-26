import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

from check_reports import check_reports


class ReportTest(unittest.TestCase):
    def setUp(self):
        folder = TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.target = Path(folder.name)

    def report(self, name, directory="surefire-reports", tests=1, skipped=0, failures=0, errors=0):
        path = self.target / directory
        path.mkdir(exist_ok=True)
        (path / f"TEST-{name}.xml").write_text(
            f'<testsuite name="com.sdmtechworld.ticketmanager.{name}" tests="{tests}" '
            f'skipped="{skipped}" errors="{errors}" failures="{failures}"/>'
        )

    def test_combines_surefire_and_failsafe(self):
        self.report("UnitTest")
        self.report("IntegrationTest", "failsafe-reports")
        check_reports(self.target, ["UnitTest", "IntegrationTest"])

    def test_unrelated_report_cannot_replace_missing_suite(self):
        self.report("OtherTest")
        with self.assertRaisesRegex(ValueError, "RequiredTest"):
            check_reports(self.target, ["RequiredTest"])

    def test_rejects_empty_skipped_or_failed_suites(self):
        for counts in (dict(tests=0), dict(tests=2, skipped=1), dict(failures=1), dict(errors=1)):
            with self.subTest(counts=counts):
                self.report("RequiredTest", **counts)
                with self.assertRaisesRegex(ValueError, "RequiredTest"):
                    check_reports(self.target, ["RequiredTest"])
