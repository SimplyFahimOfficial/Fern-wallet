package fern.automate.base.github

import arrow.core.Either
import arrow.core.raise.either
import fern.automate.base.Constants
import fern.automate.base.ensureArgument
import fern.automate.base.github.model.GitHubIssueNumber
import fern.automate.base.github.model.GitHubPAT
import fern.automate.base.parseAsMap

data class GitHubIssueArgs(
    val pat: GitHubPAT,
    val issueNumber: GitHubIssueNumber
)

fun parseArgs(argsList: List<String>): Either<String, GitHubIssueArgs> = either {
    val args = argsList.parseAsMap()

    val gitHubPAT = ensureArgument(args, Constants.ARG_GITHUB_PAT)
    val issueId = ensureArgument(args, Constants.ARG_ISSUE_NUMBER)

    GitHubIssueArgs(
        pat = GitHubPAT.from(gitHubPAT).bind(),
        issueNumber = GitHubIssueNumber.from(issueId).bind(),
    )
}