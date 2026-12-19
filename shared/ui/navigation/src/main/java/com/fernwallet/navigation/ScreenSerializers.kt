package com.fernwallet.navigation

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.util.UUID

/** Screens are saved as JSON text (ids and primitives only), so a saved back stack can't grow with the data. */
internal object UuidAsString : KSerializer<UUID> {
    override val descriptor = PrimitiveSerialDescriptor("UUID", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: UUID): Unit = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): UUID = UUID.fromString(decoder.decodeString())
}

internal object UuidListSerializer : KSerializer<List<UUID>> by ListSerializer(UuidAsString)

internal object ImmutableUuidListSerializer : KSerializer<ImmutableList<UUID>> {
    private val delegate = ListSerializer(UuidAsString)
    override val descriptor = delegate.descriptor
    override fun serialize(encoder: Encoder, value: ImmutableList<UUID>): Unit =
        delegate.serialize(encoder, value)
    override fun deserialize(decoder: Decoder): ImmutableList<UUID> = delegate.deserialize(decoder).toImmutableList()
}

// "type" is a property of some screens, so the polymorphic discriminator needs another name.
internal val ScreenJson = Json {
    classDiscriminator = "screen"
    ignoreUnknownKeys = true
}
