package fern.automate.base.github

import arrow.core.Either
import fern.automate.base.github.model.GitHubComment
import fern.automate.base.github.model.GitHubIssue
import fern.automate.base.github.model.GitHubIssueNumber
import fern.automate.base.github.model.GitHubLabel
import fern.automate.base.github.model.GitHubPAT
import fern.automate.base.github.model.GitHubUsername
import fern.automate.base.github.model.NotBlankTrimmedString

interface GitHubService {
    suspend fun fetchIssue(
        issueNumber: GitHubIssueNumber
    ): Either<Throwable, GitHubIssue>

    suspend fun fetchIssueLabels(
        issueNumber: GitHubIssueNumber
    ): Either<Throwable, List<GitHubLabel>>

    suspend fun fetchIssueComments(
        issueNumber: GitHubIssueNumber
    ): Either<Throwable, List<GitHubComment>>

    suspend fun commentIssue(
        pat: GitHubPAT,
        issueNumber: GitHubIssueNumber,
        text: NotBlankTrimmedString
    ): Either<Throwable, Unit>

    suspend fun assignIssue(
        pat: GitHubPAT,
        issueNumber: GitHubIssueNumber,
        assignee: GitHubUsername
    ): Either<Throwable, Unit>
}
