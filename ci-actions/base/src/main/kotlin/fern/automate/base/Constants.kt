package fern.automate.base

object Constants {
    // Dormant tooling (no workflow runs issue-assign or issue-create-comment): set both to the account whose
    // token it would use.
    const val FERN_ADMIN = "SimplyFahimOfficial"
    const val ARG_GITHUB_PAT = "gitHubPAT"
    const val ARG_ISSUE_NUMBER = "issueNumber"
    const val FERN_BOT_USERNAME = "github-actions[bot]"

    const val ISSUES_URL = "https://github.com/SimplyFahimOfficial/Fern-wallet/issues"
    const val CONTRIBUTING_URL = "https://github.com/SimplyFahimOfficial/Fern-wallet/blob/main/CONTRIBUTING.md"
}
