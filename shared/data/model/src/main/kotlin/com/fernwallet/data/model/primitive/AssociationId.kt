package com.fernwallet.data.model.primitive

import com.fernwallet.data.model.sync.UniqueId
import java.util.UUID

@JvmInline
value class AssociationId(override val value: UUID) : UniqueId