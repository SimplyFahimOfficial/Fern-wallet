package com.fernwallet.data.model.sync

interface Identifiable<ID : UniqueId> {
    val id: ID
}
