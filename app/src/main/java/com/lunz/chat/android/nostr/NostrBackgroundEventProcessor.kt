package com.lunz.chat.nostr

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import com.lunz.chat.model.DeliveryStatus
import com.lunz.chat.services.AppStateStore
import com.lunz.chat.ui.ChatState
import com.lunz.chat.ui.DataManager
import com.lunz.chat.ui.MessageManager
import com.lunz.chat.ui.NoiseSessionDelegate
import com.lunz.chat.ui.PrivateChatManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Process-owned Nostr event processing.
 *
 * Relay subscriptions must remain useful when no Activity exists, so their handlers cannot be
 * borrowed from a ViewModel. This processor owns only application-scoped collaborators and writes
 * messages to [AppStateStore], which the next UI instance hydrates from.
 */
internal class NostrBackgroundEventProcessor(
    application: Application,
    parentScope: CoroutineScope,
    participantStore: GeohashParticipantStore = NostrBackgroundRuntime.participants,
    processingDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
    signatureVerificationDispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    private val scope = CoroutineScope(
        parentScope.coroutineContext + processingDispatcher
    )
    private val state = ChatState(scope)
    private val dataManager = DataManager(application.applicationContext).apply {
        state.setNickname(loadNickname())
        loadBlockedUsers()
        loadGeohashBlockedUsers()
    }
    private val messageManager = MessageManager(state)
    private val geohashRepository = GeohashRepository(application, state, dataManager, scope, participantStore)
    private val privateChatManager = PrivateChatManager(
        state = state,
        messageManager = messageManager,
        dataManager = dataManager,
        noiseSessionDelegate = object : NoiseSessionDelegate {
            override fun hasEstablishedSession(peerID: String): Boolean = false
            override fun initiateHandshake(peerID: String) = Unit
            override fun getMyPeerID(): String = ""
        },
        trackUnreadMessages = false
    )
    private val geohashMessageHandler = GeohashMessageHandler(
        application = application,
        repo = geohashRepository,
        scope = scope,
        dataManager = dataManager,
        addChannelMessage = AppStateStore::addChannelMessage,
        signatureVerificationDispatcher = signatureVerificationDispatcher
    )
    private val directMessageHandler = NostrDirectMessageHandler(
        application = application,
        state = state,
        privateChatManager = privateChatManager,
        updateDeliveryStatus = ::updateDeliveryStatus,
        scope = scope,
        repo = geohashRepository,
        dataManager = dataManager
    )

    private val prefs = application.applicationContext.getSharedPreferences("lunz_prefs", Context.MODE_PRIVATE)
    @Volatile private var blockListsDirty = false
    @Volatile private var loadedBlockListGeneration = DataManager.blockListGeneration()
    private val prefsChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key.contains("blocked", ignoreCase = true)) {
            blockListsDirty = true
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefsChangeListener)
        // Keep the headless state aligned with messages sent or received through other transports.
        // This preserves duplicate detection and focused-conversation behavior without retaining UI.
        scope.launch {
            AppStateStore.privateMessages.collect(state::setPrivateChats)
        }
        scope.launch {
            AppStateStore.nickname.collect(state::setNickname)
        }
        scope.launch {
            AppStateStore.selectedPrivateChatPeer.collect(state::setSelectedPrivateChatPeer)
        }
    }

    fun onAccountDm(event: NostrEvent, identity: NostrIdentity) {
        refreshBlockLists()
        directMessageHandler.onGiftWrap(event, "", identity)
    }

    fun onGeohashMessage(event: NostrEvent, geohash: String) {
        refreshBlockLists()
        geohashMessageHandler.onEvent(event, geohash)
    }

    fun onGeohashDm(event: NostrEvent, geohash: String, identity: NostrIdentity) {
        refreshBlockLists()
        directMessageHandler.onGiftWrap(event, geohash, identity)
    }

    fun conversationGeohash(conversationKey: String): String? =
        geohashRepository.getConversationGeohash(conversationKey)
            ?: GeohashConversationRegistry.get(conversationKey)

    fun displayNameForNostrPubkey(pubkeyHex: String): String =
        geohashRepository.displayNameForNostrPubkeyUI(pubkeyHex)

    fun displayNameForGeohashConversation(pubkeyHex: String, sourceGeohash: String): String =
        geohashRepository.displayNameForGeohashConversation(pubkeyHex, sourceGeohash)

    private fun updateDeliveryStatus(messageId: String, status: DeliveryStatus) {
        messageManager.updateMessageDeliveryStatus(messageId, status)
        // The headless state may not yet contain a just-sent UI message. Update the process store
        // unconditionally so a delivery/read receipt can never be lost during Activity handoff.
        AppStateStore.updatePrivateMessageStatus(messageId, status)
    }

    private fun refreshBlockLists() {
        val currentGeneration = DataManager.blockListGeneration()
        if (!blockListsDirty && currentGeneration == loadedBlockListGeneration) return
        blockListsDirty = false
        loadedBlockListGeneration = currentGeneration
        dataManager.loadBlockedUsers()
        dataManager.loadGeohashBlockedUsers()
    }
}
