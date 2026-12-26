"""Require successful execution of the Ticket Manager test suites."""

from pathlib import Path
from xml.etree import ElementTree

# Keep the baseline independent of source discovery so deleting a suite fails CI.
REQUIRED = (
    "AdminBootstrapTest",
    "CommentMigrationTest",
    "HealthTest",
    "LoginTest",
    "PersistenceTest",
    "RegistrationTest",
    "RepositoryTest",
    "RouteSecurityTest",
    "TicketLifecycleTest",
    "TicketMigrationTest",
    "UserManagementTest",
    "comment.CommentApiTest",
    "config.DatabaseConfigurationTest",
    "config.OpenApiTest",
    "dashboard.DashboardApiTest",
    "security.AccessPolicyTest",
    "security.JwtConfigurationTest",
    "ticket.TicketApiTest",
    "ticket.TicketDtoTest",
    "validation.RequestValidationTest",
)


def check_reports(target, required):
    passed = set()
    for directory in ("surefire-reports", "failsafe-reports"):
        for report in (target / directory).glob("TEST-*.xml"):
            suite = ElementTree.parse(report).getroot()
            if (int(suite.attrib["tests"]) > 0
                    and all(int(suite.attrib[key]) == 0 for key in ("errors", "failures", "skipped"))):
                passed.add(suite.attrib["name"])
    missing = [name for name in required if f"com.sdmtechworld.ticketmanager.{name}" not in passed]
    if missing:
        raise ValueError("Missing, empty, skipped or unsuccessful suites: " + ", ".join(missing))


if __name__ == "__main__":
    check_reports(Path("target"), REQUIRED)
