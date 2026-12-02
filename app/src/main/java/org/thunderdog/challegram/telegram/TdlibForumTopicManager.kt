package org.thunderdog.challegram.telegram

import me.vkryl.core.reference.ReferenceList
import me.vkryl.core.reference.ReferenceMap
import org.drinkless.tdlib.TdApi.*
import org.thunderdog.challegram.Log
import org.thunderdog.challegram.data.TD
import org.thunderdog.challegram.unsorted.Settings
import tgx.td.equalsTo
import java.util.concurrent.ConcurrentHashMap
import kotlin.contracts.ExperimentalContracts

class TdlibForumTopicManager(
  tdlib: Tdlib
) : TdlibDataManager<TdlibForumTopicManager.Key, ForumTopic, TdlibForumTopicManager.Entry>(tdlib) {
  data class Key(
    @JvmField val chatId: Long,
    @JvmField val forumTopicId: Int
  )
  class Entry : AbstractEntry<Key, ForumTopic> {
    @JvmField val forumTopicId: Int

    constructor(key: Key, value: ForumTopic?, error: Error?) : super(key, value, error) {
      this.forumTopicId = key.forumTopicId
    }
  }

  interface Watcher : TdlibDataManager.Watcher<Key, ForumTopic, Entry> {
    fun onForumTopicLoaded (context: TdlibForumTopicManager, entry: Entry)

    override fun onEntryLoaded(context: TdlibDataManager<Key, ForumTopic, Entry>, entry: Entry) {
      onForumTopicLoaded(context as TdlibForumTopicManager, entry)
    }
  }

  interface Observer {
    fun onTopicFound(key: Key, topic: ForumTopic, inPlace: Boolean)
    fun onTopicUpdated(key: Key, topic: ForumTopic)
    fun onTopicInfoUpdated(key: Key, topicInfo: ForumTopicInfo)
    fun onTopicLoadFailed(key: Key, error: Error)
  }

  fun interface UnreadStateListener {
    fun onForumUnreadStateChanged(chatId: Long)
  }

  class UnreadState(
    @JvmField val unreadTopicCount: Int,
    @JvmField val unreadMessageCount: Int,
    @JvmField val unmutedUnreadMessageCount: Int,
    @JvmField val hasUnmutedUnreadTopics: Boolean
  ) {
    companion object {
      @JvmField val EMPTY = UnreadState(0, 0, 0, false)
    }
  }

  private data class TopicLinkKey(val key: Key, val username: String?)

  private val observers = ReferenceMap<Key, Observer>(true)
  private val topicLinks = ConcurrentHashMap<TopicLinkKey, MessageLink>()

  private val topicNames = ConcurrentHashMap<Key, String>()
  private val chatTopicIds = ConcurrentHashMap<Long, MutableSet<Int>>()

  private val unreadStateListeners = ReferenceList<UnreadStateListener>(true)
  private val requestedUnreadStateChatIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()
  private val trackedUnreadStateChatIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()

  private val refreshLock = Any()
  private val pendingRefreshes = LinkedHashSet<Key>()
  private val activeRefreshes = HashSet<Key>()
  private val dirtyRefreshes = HashSet<Key>()

  init {
    tdlib.listeners().addCleanupListener(object : CleanupStartupDelegate {
      override fun onPerformRestart() {
        requestedUnreadStateChatIds.clear()
        trackedUnreadStateChatIds.clear()
      }
    })
  }

  override fun onEntryStored(entry: Entry) {
    chatTopicIds.computeIfAbsent(entry.key.chatId) { ConcurrentHashMap.newKeySet() }.add(entry.forumTopicId)
    val name = entry.value?.info?.name ?: return
    if (topicNames.put(entry.key, name) != name) {
      Settings.instance().putString(topicNameKey(entry.key), name)
    }
  }

  override fun onEntryRemoved(entry: Entry) {
    chatTopicIds[entry.key.chatId]?.remove(entry.forumTopicId)
    topicNames.remove(entry.key)
    Settings.instance().remove(topicNameKey(entry.key))
  }

  override fun onEntriesCleared() {
    chatTopicIds.clear()
    topicNames.clear()
    Settings.instance().pmc().removeByPrefix(TdlibSettingsManager.key(TOPIC_NAME_PREFIX, tdlib.id()))
  }

  private fun topicNameKey(key: Key): String =
    TdlibSettingsManager.key("$TOPIC_NAME_PREFIX${key.chatId}_${key.forumTopicId}", tdlib.id())

  fun cachedTopicName(key: Key): String? =
    find(key)?.value?.info?.name
      ?: topicNames[key]
      ?: Settings.instance().getString(topicNameKey(key), null)?.also { topicNames[key] = it }

  override fun newEntry(key: Key, value: ForumTopic?, error: Error?): Entry =
    Entry(key, value, error)

  override fun requestData(contextId: Int, keysToRequest: Collection<Key>) {
    for (key in keysToRequest) {
      sendGetForumTopic(key) { forumTopic, error ->
        if (!isCancelled(contextId)) {
          if (error != null) {
            processError(contextId, key, error)
          } else {
            processData(contextId, key, forumTopic.withConsistentUnreadCount())
          }
        }
      }
    }
  }

  private fun sendGetForumTopic(key: Key, handler: Tdlib.ResultHandler<ForumTopic>) {
    tdlib.send(GetForumTopic(key.chatId, key.forumTopicId), handler)
  }

  fun requestTopic(key: Key, handler: Tdlib.ResultHandler<ForumTopic>) {
    sendGetForumTopic(key) { topic, error ->
      if (error == null) {
        applyTopic(key, topic)
      }
      handler.onResult(topic, error)
    }
  }

  fun requestTopics(request: GetForumTopics, handler: Tdlib.ResultHandler<ForumTopics>) {
    tdlib.send(request) { topics, error ->
      if (error == null) {
        for (topic in topics.topics) {
          applyTopic(Key(topic.info.chatId, topic.info.forumTopicId), topic)
        }
      }
      handler.onResult(topics, error)
    }
  }

  fun cachedTopics(chatId: Long): List<ForumTopic> =
    chatTopicIds[chatId].orEmpty().mapNotNull { forumTopicId -> find(Key(chatId, forumTopicId))?.value }

  fun addUnreadStateListener(listener: UnreadStateListener) {
    unreadStateListeners.add(listener)
  }

  fun removeUnreadStateListener(listener: UnreadStateListener) {
    unreadStateListeners.remove(listener)
  }

  fun unreadState(chatId: Long): UnreadState? {
    if (!trackedUnreadStateChatIds.contains(chatId)) {
      requestUnreadState(chatId)
      return null
    }
    var unreadTopicCount = 0
    var unreadMessageCount = 0
    var unmutedUnreadMessageCount = 0
    for (topic in cachedTopics(chatId)) {
      if (topic.unreadCount > 0) {
        unreadTopicCount++
        unreadMessageCount += topic.unreadCount
        if (!tdlib.isForumTopicMuted(chatId, topic)) {
          unmutedUnreadMessageCount += topic.unreadCount
        }
      }
    }
    return UnreadState(unreadTopicCount, unreadMessageCount, unmutedUnreadMessageCount, unmutedUnreadMessageCount > 0)
  }

  fun isUnreadStateTracked(chatId: Long): Boolean =
    trackedUnreadStateChatIds.contains(chatId)

  fun isUnreadStatePending(chatId: Long): Boolean =
    requestedUnreadStateChatIds.contains(chatId) && !trackedUnreadStateChatIds.contains(chatId)

  fun pendingUnreadStateChatIds(): Set<Long> =
    requestedUnreadStateChatIds.filterTo(HashSet()) { !trackedUnreadStateChatIds.contains(it) }

  fun unreadStateChatIds(): Set<Long> =
    HashSet(trackedUnreadStateChatIds)

  fun requestUnreadState(chatId: Long): Boolean {
    if (!requestedUnreadStateChatIds.add(chatId)) {
      return false
    }
    requestTopics(GetForumTopics(chatId, "", 0, false, false, 0, 0L, 0, UNREAD_STATE_TOPICS_LIMIT)) { _, error ->
      if (error != null) {
        requestedUnreadStateChatIds.remove(chatId)
        Log.e("Failed to load forum topics for unread state %d: %s", chatId, TD.toErrorString(error))
        notifyUnreadStateChanged(chatId)
      } else {
        trackedUnreadStateChatIds.add(chatId)
        notifyUnreadStateChanged(chatId)
      }
    }
    return true
  }

  @TdlibThread
  fun refreshUnreadTopics() {
    for (chatId in trackedUnreadStateChatIds) {
      for (topic in cachedTopics(chatId)) {
        if (topic.unreadCount > 0) {
          refresh(Key(chatId, topic.info.forumTopicId))
        }
      }
    }
  }

  private fun notifyUnreadStateChanged(chatId: Long) {
    for (listener in unreadStateListeners) {
      listener.onForumUnreadStateChanged(chatId)
    }
  }

  private fun onTopicChanged(key: Key, prevValue: ForumTopic?, newValue: ForumTopic) {
    if (trackedUnreadStateChatIds.contains(key.chatId) &&
      (prevValue == null ||
        (prevValue.unreadCount > 0) != (newValue.unreadCount > 0) ||
        !prevValue.notificationSettings.equalsTo(newValue.notificationSettings))) {
      notifyUnreadStateChanged(key.chatId)
    }
  }

  fun cachedTopicLink(key: Key): MessageLink? =
    topicLinks[TopicLinkKey(key, tdlib.chatUsername(key.chatId))]

  fun requestTopicLink(key: Key, handler: Tdlib.ResultHandler<MessageLink>) {
    val linkKey = TopicLinkKey(key, tdlib.chatUsername(key.chatId))
    val cached = topicLinks[linkKey]
    if (cached != null) {
      handler.onResult(cached, null)
      return
    }
    tdlib.send(GetForumTopicLink(key.chatId, key.forumTopicId)) { link, error ->
      if (error == null) {
        topicLinks[linkKey] = link
      }
      handler.onResult(link, error)
    }
  }

  fun refresh(key: Key) {
    synchronized(refreshLock) {
      if (activeRefreshes.contains(key)) {
        dirtyRefreshes.add(key)
        return
      }
      if (!pendingRefreshes.add(key) || pendingRefreshes.size > 1) {
        return
      }
    }
    tdlib.runOnUiThread(this::performPendingRefreshes, REFRESH_DELAY_MS)
  }

  private fun refreshIfObserved(key: Key) {
    if (observers.has(key) || trackedUnreadStateChatIds.contains(key.chatId)) {
      refresh(key)
    }
  }

  private fun performPendingRefreshes() {
    val keys: List<Key>
    synchronized(refreshLock) {
      keys = ArrayList(pendingRefreshes)
      pendingRefreshes.clear()
      activeRefreshes.addAll(keys)
    }
    for (key in keys) {
      sendGetForumTopic(key) { topic, error ->
        if (error != null) {
          Log.e("Failed to refresh forum topic %s: %s", key, TD.toErrorString(error))
          if (isTopicGone(error)) {
            removeTopic(key, error)
          }
        } else {
          applyTopic(key, topic)
        }
        val isDirty = synchronized(refreshLock) {
          activeRefreshes.remove(key)
          dirtyRefreshes.remove(key)
        }
        if (isDirty) {
          refresh(key)
        }
      }
    }
  }

  private fun isTopicGone(error: Error): Boolean =
    error.code == ERROR_CODE_BAD_REQUEST || error.code == ERROR_CODE_NOT_FOUND

  private fun removeTopic(key: Key, error: Error) {
    val prevValue = find(key)?.value
    if (!removeEntry(key)) {
      return
    }
    if (prevValue != null && prevValue.unreadCount > 0 && trackedUnreadStateChatIds.contains(key.chatId)) {
      notifyUnreadStateChanged(key.chatId)
    }
    observers.iterate(key) { observer ->
      observer.onTopicLoadFailed(key, error)
    }
  }

  @TdlibThread
  private fun applyTopic(key: Key, received: ForumTopic) {
    val topic = received.withConsistentUnreadCount()
    synchronized(refreshLock) {
      pendingRefreshes.remove(key)
    }
    var prevValue: ForumTopic? = null
    var newValue: ForumTopic = topic
    val isReplaced = replaceExisting(key) { oldValue, _ ->
      prevValue = oldValue
      newValue = reconcile(oldValue, topic)
      newValue
    }
    if (!isReplaced) {
      putData(key, topic)
      onTopicChanged(key, null, topic)
      return
    }
    onTopicChanged(key, prevValue, newValue)
    val prevInfo = prevValue?.info
    observers.iterate(key) { observer ->
      if (prevInfo == null) {
        observer.onTopicFound(key, newValue, true)
      } else {
        if (!prevInfo.equalsTo(newValue.info)) {
          observer.onTopicInfoUpdated(key, newValue.info)
        }
        observer.onTopicUpdated(key, newValue)
      }
    }
  }

  private fun reconcile(prevValue: ForumTopic?, topic: ForumTopic): ForumTopic {
    if (prevValue == null ||
      (topic.lastReadInboxMessageId >= prevValue.lastReadInboxMessageId &&
        topic.lastReadOutboxMessageId >= prevValue.lastReadOutboxMessageId)) {
      return topic
    }
    val lastReadInboxMessageId = maxOf(topic.lastReadInboxMessageId, prevValue.lastReadInboxMessageId)
    return topic.copy(
      unreadCount = if (isFullyRead(topic.lastMessage, lastReadInboxMessageId)) 0 else topic.unreadCount,
      lastReadInboxMessageId = lastReadInboxMessageId,
      lastReadOutboxMessageId = maxOf(topic.lastReadOutboxMessageId, prevValue.lastReadOutboxMessageId)
    )
  }

  private fun notifyTopicUpdated(key: Key, topic: ForumTopic) {
    observers.iterate(key) { observer ->
      observer.onTopicUpdated(key, topic)
    }
  }

  @OptIn(ExperimentalContracts::class)
  @TdlibThread
  fun updateForumTopic(update: UpdateForumTopic) {
    val key = Key(update.chatId, update.forumTopicId)
    var needRefresh = false
    var oldValue: ForumTopic? = null
    var newValue: ForumTopic? = null
    replaceExisting(key) { prevValue, _ ->
      if (prevValue == null) {
        return@replaceExisting null
      }
      oldValue = prevValue
      val lastReadInboxMessageId = maxOf(prevValue.lastReadInboxMessageId, update.lastReadInboxMessageId)
      val lastReadOutboxMessageId = maxOf(prevValue.lastReadOutboxMessageId, update.lastReadOutboxMessageId)
      val inboxChanged = lastReadInboxMessageId != prevValue.lastReadInboxMessageId
      val unreadCount = if (isFullyRead(prevValue.lastMessage, lastReadInboxMessageId)) 0 else prevValue.unreadCount
      needRefresh = inboxChanged && unreadCount > 0
      if (!inboxChanged &&
        unreadCount == prevValue.unreadCount &&
        lastReadOutboxMessageId == prevValue.lastReadOutboxMessageId &&
        update.isPinned == prevValue.isPinned &&
        update.unreadMentionCount == prevValue.unreadMentionCount &&
        update.unreadReactionCount == prevValue.unreadReactionCount &&
        update.unreadPollVoteCount == prevValue.unreadPollVoteCount &&
        update.notificationSettings.equalsTo(prevValue.notificationSettings) &&
        update.draftMessage.equalsTo(prevValue.draftMessage)) {
        return@replaceExisting null
      }
      prevValue.copy(
        isPinned = update.isPinned,
        unreadCount = unreadCount,
        lastReadInboxMessageId = lastReadInboxMessageId,
        lastReadOutboxMessageId = lastReadOutboxMessageId,
        unreadMentionCount = update.unreadMentionCount,
        unreadReactionCount = update.unreadReactionCount,
        unreadPollVoteCount = update.unreadPollVoteCount,
        notificationSettings = update.notificationSettings,
        draftMessage = update.draftMessage
      ).also { newValue = it }
    }
    newValue?.let {
      onTopicChanged(key, oldValue, it)
      notifyTopicUpdated(key, it)
    }
    if (needRefresh) {
      refreshIfObserved(key)
    }
  }

  @TdlibThread
  fun updateForumTopicInfo(update: UpdateForumTopicInfo) {
    val key = Key(
      update.info.chatId,
      update.info.forumTopicId
    )
    val isUpdated = replaceExisting(key) { prevValue, _ ->
      prevValue?.copy(info = update.info)
    }
    if (isUpdated) {
      observers.iterate(key) { observer ->
        observer.onTopicInfoUpdated(key, update.info)
      }
    }
  }

  @TdlibThread
  fun updateNewMessage(message: Message) {
    val forumTopicId = (message.topicId as? MessageTopicForum)?.forumTopicId ?: return
    val key = Key(message.chatId, forumTopicId)
    var oldValue: ForumTopic? = null
    var newValue: ForumTopic? = null
    replaceExisting(key) { prevValue, _ ->
      if (prevValue == null || message.id <= (prevValue.lastMessage?.id ?: 0L)) {
        return@replaceExisting null
      }
      oldValue = prevValue
      val isUnread = !message.isOutgoing && message.id > prevValue.lastReadInboxMessageId
      prevValue.copy(
        lastMessage = message,
        unreadCount = if (isUnread) prevValue.unreadCount + 1 else prevValue.unreadCount
      ).also { newValue = it }
    }
    val topic = newValue
    if (topic != null) {
      onTopicChanged(key, oldValue, topic)
      notifyTopicUpdated(key, topic)
      refreshIfObserved(key)
    } else {
      requestIfUnreadStateTracked(key, message)
    }
  }

  private fun requestIfUnreadStateTracked(key: Key, message: Message) {
    if (message.isOutgoing || !trackedUnreadStateChatIds.contains(key.chatId) || find(key) != null) {
      return
    }
    requestTopic(key) { _, error ->
      if (error != null) {
        Log.e("Failed to load forum topic %s: %s", key, TD.toErrorString(error))
      }
    }
  }

  @TdlibThread
  fun updateMessageSendSucceeded(message: Message, oldMessageId: Long) {
    val forumTopicId = (message.topicId as? MessageTopicForum)?.forumTopicId ?: return
    val key = Key(message.chatId, forumTopicId)
    var newValue: ForumTopic? = null
    replaceExisting(key) { prevValue, _ ->
      if (prevValue?.lastMessage?.id == oldMessageId) {
        prevValue.copy(lastMessage = message).also { newValue = it }
      } else {
        null
      }
    }
    newValue?.let { notifyTopicUpdated(key, it) }
  }

  @TdlibThread
  fun updateMessagesDeleted(chatId: Long, sortedMessageIds: LongArray) {
    if (sortedMessageIds.isEmpty()) {
      return
    }
    val maxMessageId = sortedMessageIds.last()
    for (entry in entries()) {
      val topic = entry.value
      if (entry.key.chatId != chatId || topic == null) {
        continue
      }
      val lastMessageId = topic.lastMessage?.id ?: 0L
      val isLastMessageDeleted = lastMessageId != 0L && sortedMessageIds.binarySearch(lastMessageId) >= 0
      val isUnreadMessageDeleted = topic.unreadCount > 0 && maxMessageId > topic.lastReadInboxMessageId
      if (isLastMessageDeleted || isUnreadMessageDeleted) {
        refreshIfObserved(entry.key)
      }
    }
  }

  fun findAndObserve(key: Key, observer: Observer): Entry? {
    observers.add(key, observer)
    return findOrRequest(key) { entry, inPlace ->
      if (entry.error != null) {
        observer.onTopicLoadFailed(key, entry.error)
      } else if (!entry.isNotFound) {
        observer.onTopicFound(key, entry.value!!, inPlace)
      }
    }
  }

  fun stopObserving(key: Key, observer: Observer) {
    observers.remove(key, observer)
  }

  companion object {
    private const val TOPIC_NAME_PREFIX = "forum_topic_name_"
    private const val REFRESH_DELAY_MS = 300L
    private const val UNREAD_STATE_TOPICS_LIMIT = 100
    private const val ERROR_CODE_BAD_REQUEST = 400
    private const val ERROR_CODE_NOT_FOUND = 404

    @JvmStatic
    fun isFullyRead(lastMessage: Message?, lastReadInboxMessageId: Long): Boolean =
      lastMessage != null && lastReadInboxMessageId >= lastMessage.id
  }
}

private fun ForumTopic.withConsistentUnreadCount(): ForumTopic =
  if (unreadCount > 0 && TdlibForumTopicManager.isFullyRead(lastMessage, lastReadInboxMessageId)) copy(unreadCount = 0) else this

private fun ForumTopic.copy(
  info: ForumTopicInfo = this.info,
  lastMessage: Message? = this.lastMessage,
  order: Long = this.order,
  isPinned: Boolean = this.isPinned,
  unreadCount: Int = this.unreadCount,
  lastReadInboxMessageId: Long = this.lastReadInboxMessageId,
  lastReadOutboxMessageId: Long = this.lastReadOutboxMessageId,
  unreadMentionCount: Int = this.unreadMentionCount,
  unreadReactionCount: Int = this.unreadReactionCount,
  unreadPollVoteCount: Int = this.unreadPollVoteCount,
  notificationSettings: ChatNotificationSettings = this.notificationSettings,
  draftMessage: DraftMessage? = this.draftMessage
): ForumTopic = ForumTopic(
  info,
  lastMessage,
  order,
  isPinned,
  unreadCount,
  lastReadInboxMessageId,
  lastReadOutboxMessageId,
  unreadMentionCount,
  unreadReactionCount,
  unreadPollVoteCount,
  notificationSettings,
  draftMessage
)

private fun ForumTopicInfo.equalsTo(b: ForumTopicInfo): Boolean =
  this.chatId == b.chatId &&
    this.forumTopicId == b.forumTopicId &&
    this.name == b.name &&
    this.icon.color == b.icon.color &&
    this.icon.customEmojiId == b.icon.customEmojiId &&
    this.creationDate == b.creationDate &&
    this.creatorId.equalsTo(b.creatorId) &&
    this.isGeneral == b.isGeneral &&
    this.isOutgoing == b.isOutgoing &&
    this.isClosed == b.isClosed &&
    this.isHidden == b.isHidden &&
    this.isNameImplicit == b.isNameImplicit

private fun ChatNotificationSettings.equalsTo(b: ChatNotificationSettings): Boolean =
  this.useDefaultMuteFor == b.useDefaultMuteFor &&
    this.muteFor == b.muteFor &&
    this.useDefaultSound == b.useDefaultSound &&
    this.soundId == b.soundId &&
    this.useDefaultShowPreview == b.useDefaultShowPreview &&
    this.showPreview == b.showPreview &&
    this.useDefaultMuteStories == b.useDefaultMuteStories &&
    this.muteStories == b.muteStories &&
    this.useDefaultStorySound == b.useDefaultStorySound &&
    this.storySoundId == b.storySoundId &&
    this.useDefaultShowStoryPoster == b.useDefaultShowStoryPoster &&
    this.showStoryPoster == b.showStoryPoster &&
    this.useDefaultDisablePinnedMessageNotifications == b.useDefaultDisablePinnedMessageNotifications &&
    this.disablePinnedMessageNotifications == b.disablePinnedMessageNotifications &&
    this.useDefaultDisableMentionNotifications == b.useDefaultDisableMentionNotifications &&
    this.disableMentionNotifications == b.disableMentionNotifications
