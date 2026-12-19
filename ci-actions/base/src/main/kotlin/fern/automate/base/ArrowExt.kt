package fern.automate.base

import arrow.core.Either

fun <A, B> Either<A, B>.getOrThrow(): B {
    return fold(
        ifLeft = { throw FernError(it.toString()) },
        ifRight = { it }
    )
}
