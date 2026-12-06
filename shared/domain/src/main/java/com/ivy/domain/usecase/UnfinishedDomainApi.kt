package com.ivy.domain.usecase

/**
 * Marks domain functions whose body is still `TODO()`: calling one throws [NotImplementedError].
 * Using one is a compile error, so nobody can inject these use cases and crash the balance path.
 * Remove the marker when the single ledger (ARCH-02) implements or replaces them.
 */
@RequiresOptIn(
    message = "Not implemented yet: throws NotImplementedError at run time (ARCH-01, ARCH-02).",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FUNCTION)
annotation class UnfinishedDomainApi
