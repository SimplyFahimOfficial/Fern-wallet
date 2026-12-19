package fern.automate.issue.create

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import fern.automate.base.Constants
import fern.automate.base.FernError
import fern.automate.base.github.GitHubIssueArgs
import fern.automate.base.github.GitHubService
import fern.automate.base.github.GitHubServiceImpl
import fern.automate.base.github.model.GitHubIssue
import fern.automate.base.github.model.NotBlankTrimmedString
import fern.automate.base.github.parseArgs
import fern.automate.base.ktor.ktorClientScope
import kotlinx.coroutines.runBlocking

data class Context(
    val gitHubService: GitHubService,
) : GitHubService by gitHubService

fun main(args: Array<String>): Unit = runBlocking {
    ktorClientScope {
        val context = Context(
            gitHubService = GitHubServiceImpl(
                ktorClient = ktorClient,
            ),
        )
        val result = execute(context, args).fold(
            ifLeft = { throw FernError("TASK FAILED: $it") },
            ifRight = { "TASK SUCCESSFUL: $it" }
        )
        println("[ISSUE-ASSIGN] $result")
    }
}

private suspend fun execute(gitHub: GitHubService, argsArr: Array<String>): Either<String, String> = either {
    val args = parseArgs(argsArr.toList()).bind()

    val issue = gitHub.fetchIssue(args.issueNumber).mapLeft {
        "Failed to fetch Issue #${args.issueNumber.value}"
    }.bind()
    comment(gitHub, args, commentText(issue))
}

fun commentText(
    issue: GitHubIssue
): String = buildString {
    append("Thank you @${issue.creator.username.value} for raising Issue #${issue.number.value}! \uD83D\uDE80")
    append("\n")
    val guidelinesUrl = "**[Contribution Guidelines](${Constants.CONTRIBUTING_URL}) \uD83D\uDCDA**"
    append("What's next? Read our $guidelinesUrl.")
    append("\n\n")
    append("_Tagging @${Constants.FERN_ADMIN} for review & approval \uD83D\uDC40_")
}

private suspend fun Raise<String>.comment(
    gitHub: GitHubService,
    args: GitHubIssueArgs,
    text: String
): String {
    return gitHub.commentIssue(
        pat = args.pat,
        issueNumber = args.issueNumber,
        text = NotBlankTrimmedString(text)
    ).mapLeft {
        "Failed to comment: $it"
    }.map {
        "Commented on Issue #${args.issueNumber.value}"
    }.bind()
}