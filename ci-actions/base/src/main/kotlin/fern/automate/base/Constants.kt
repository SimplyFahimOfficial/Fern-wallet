package fern.automate.base

object Constants {
    // Dormant tooling (no workflow runs issue-assign or issue-create-comment). Both are the account whose token
    // (ARG_GITHUB_PAT) posts the comments; change them if a separate account is used.
    const val FERN_ADMIN = "SimplyFahimOfficial"
    const val ARG_GITHUB_PAT = "gitHubPAT"
    const val ARG_ISSUE_NUMBER = "issueNumber"
    const val FERN_BOT_USERNAME = "SimplyFahimOfficial"

    const val ISSUES_URL = "https://github.com/SimplyFahimOfficial/Fern-wallet/issues"
    const val CONTRIBUTING_URL = "https://github.com/SimplyFahimOfficial/Fern-wallet/blob/main/CONTRIBUTING.md"
}
