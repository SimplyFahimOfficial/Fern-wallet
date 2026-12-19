package com.fernwallet.data.repository.fake

import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.data.DataObserver
import com.fernwallet.data.repository.RepositoryMemoFactory
import org.jetbrains.annotations.VisibleForTesting

@VisibleForTesting
fun fakeRepositoryMemoFactory(): RepositoryMemoFactory = RepositoryMemoFactory(
    dataObserver = DataObserver(),
    dispatchers = TestDispatchersProvider
)