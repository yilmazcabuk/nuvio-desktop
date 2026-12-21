package com.nuvio.app.features.party

enum class PartyChatStatus {
    Sent,
    Sending,
    Failed,
}

data class PartyChatMessage(
    val key: String,
    val id: Long?,
    val memberId: String,
    val name: String,
    val avatarUrl: String?,
    val avatarColor: String?,
    val body: String,
    val sentAt: Long,
    val mine: Boolean,
    val clientId: String? = null,
    val status: PartyChatStatus = PartyChatStatus.Sent,
)

data class PartyChatRoom(
    val partyId: String,
    val memberId: String,
    val members: List<PartyMember>,
)

data class PartyChatMerge(
    val messages: List<PartyChatMessage>,
    val added: List<PartyChatMessage>,
)

const val PARTY_CHAT_MAX_LENGTH = 500

fun normalizePartyMessage(text: String): String = text.trim().take(PARTY_CHAT_MAX_LENGTH)

fun PartyChatRoom.outgoingMessage(body: String, clientId: String, nowMs: Long): PartyChatMessage {
    val self = members.firstOrNull { it.id == memberId }
    return PartyChatMessage(
        key = clientId,
        id = null,
        memberId = memberId,
        name = self?.displayName.orEmpty(),
        avatarUrl = self?.avatarUrl,
        avatarColor = self?.avatarColor,
        body = body,
        sentAt = nowMs,
        mine = true,
        clientId = clientId,
        status = PartyChatStatus.Sending,
    )
}

fun PartyChatMessage.recognizeOwnMessage(ownMemberIds: Set<String>): PartyChatMessage =
    if (!mine && memberId in ownMemberIds) copy(mine = true) else this

fun mergePartyChat(
    current: List<PartyChatMessage>,
    incoming: List<PartyChatMessage>,
    replaceOlder: Boolean,
    limit: Int,
): PartyChatMerge {
    val oldestIncoming = incoming.mapNotNull { it.id }.minOrNull()
    val base = if (replaceOlder && oldestIncoming != null) {
        current.filter { it.id == null || it.id >= oldestIncoming }
    } else {
        current
    }
    val confirmed = base.filter { it.id != null }.associateByTo(mutableMapOf()) { it.id }
    val pending = base.filter { it.id == null }.toMutableList()
    val added = mutableListOf<PartyChatMessage>()
    incoming.sortedBy { it.id }.forEach { message ->
        val id = message.id ?: return@forEach
        if (id in confirmed) return@forEach
        val local = message.clientId
            ?.takeIf { message.mine }
            ?.let { clientId -> pending.firstOrNull { it.key == clientId } }
        if (local != null) {
            pending.remove(local)
            confirmed[id] = message.copy(key = local.key)
        } else {
            confirmed[id] = message
            added += message
        }
    }
    val merged = confirmed.values.sortedBy { it.id } + pending
    return PartyChatMerge(merged.takeLast(limit), added)
}
