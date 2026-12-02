package org.thunderdog.challegram.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.U;
import org.thunderdog.challegram.component.dialogs.TopicView;
import org.thunderdog.challegram.component.sticker.StickerSmallView;
import org.thunderdog.challegram.component.sticker.TGStickerObj;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.emoji.EmojiFilter;
import org.thunderdog.challegram.loader.gif.GifFile;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibForumTopicManager;
import org.thunderdog.challegram.telegram.TdlibUi;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Drawables;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.tool.Paints;
import org.thunderdog.challegram.tool.PorterDuffPaint;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.util.CharacterStyleFilter;
import org.thunderdog.challegram.widget.MaterialEditTextGroup;
import org.thunderdog.challegram.widget.NoScrollTextView;
import org.thunderdog.challegram.widget.TopicIconView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import me.vkryl.android.text.CodePointCountFilter;
import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.ColorUtils;
import me.vkryl.core.StringUtils;
import tgx.td.Td;

public class EditForumTopicController extends EditBaseController<EditForumTopicController.Args> {
  private static final int MAX_TOPIC_NAME_LENGTH = 128;
  private static final int MAX_SUGGESTIONS = 8;
  private static final int MAX_SUGGEST_WORDS = 4;
  private static final int MAX_PREMIUM_ICONS = 24;
  private static final long SUGGEST_DEBOUNCE_MS = 300L;
  private static final int SPAN_COUNT = 8;

  private static final int TYPE_PREVIEW_LABEL = 0;
  private static final int TYPE_PREVIEW = 1;
  private static final int TYPE_NAME = 2;
  private static final int TYPE_GAP = 3;
  private static final int TYPE_HEADER = 4;
  private static final int TYPE_COLORS = 5;
  private static final int TYPE_HINT = 6;
  private static final int TYPE_FIRST_MESSAGE = 7;
  private static final int TYPE_SUGGESTIONS = 8;
  private static final int TYPE_CELL_NONE = 9;
  private static final int TYPE_CELL_EMOJI = 10;
  private static final int TYPE_CELL_PREMIUM = 11;
  private static final int TYPE_CELL_FILLER = 12;
  private static final int TYPE_BOTTOM_PAD = 13;

  public static class Args {
    public final long chatId;
    public final @Nullable Runnable onDone;
    public final @Nullable TdApi.ForumTopicInfo editedTopic;
    public final String initialName;

    public Args (long chatId, @Nullable Runnable onDone) {
      this(chatId, onDone, null, "");
    }

    public Args (long chatId, @Nullable Runnable onDone, @Nullable TdApi.ForumTopicInfo editedTopic) {
      this(chatId, onDone, editedTopic, "");
    }

    public Args (long chatId, @Nullable Runnable onDone, String initialName) {
      this(chatId, onDone, null, initialName);
    }

    private Args (long chatId, @Nullable Runnable onDone, @Nullable TdApi.ForumTopicInfo editedTopic, String initialName) {
      this.chatId = chatId;
      this.onDone = onDone;
      this.editedTopic = editedTopic;
      this.initialName = initialName;
    }
  }

  private static final class Item {
    final int type;
    final int index;
    final int textRes;

    Item (int type) {
      this(type, 0, 0);
    }

    Item (int type, int index, int textRes) {
      this.type = type;
      this.index = index;
      this.textRes = textRes;
    }
  }

  private final List<TdApi.Sticker> defaultStickers = new ArrayList<>();
  private final List<TGStickerObj> emojis = new ArrayList<>();
  private final List<TGStickerObj> premiumEmojis = new ArrayList<>();
  private final List<Item> items = new ArrayList<>();
  private final List<TGStickerObj> suggestions = new ArrayList<>();

  private int color = TGTopic.defaultIconColor();
  private long customEmojiId, originalEmojiId;
  private String name = "", originalName = "";
  private String firstMessage = "";
  private boolean isEdit, isGeneral;
  private boolean suggestionsReady;
  private int suggestRequestId;
  private @Nullable TdApi.ForumTopic loadedTopic;

  private TopicView previewView;
  private TGTopic previewTopic;
  private TopicIconView iconView;
  private TextView counterView;
  private ColorsView colorsView;
  private SuggestionsView suggestionsView;
  private View nameRow, firstMessageRow;
  private IconCell noneCell;
  private GridLayoutManager layoutManager;
  private RecyclerView.Adapter<Holder> adapter;
  private final Runnable suggestRunnable = this::requestSuggestions;

  public EditForumTopicController (Context context, Tdlib tdlib) {
    super(context, tdlib);
  }

  @Override
  public int getId () {
    return R.id.controller_forumTopicEdit;
  }

  @Override
  public CharSequence getName () {
    return Lang.getString(getArgumentsStrict().editedTopic != null ? R.string.EditTopic : R.string.NewTopic);
  }

  @Override
  protected int getRecyclerBackgroundColorId () {
    return ColorId.background;
  }

  @Override
  protected void onCreateView (Context context, FrameLayoutFix contentView, RecyclerView recyclerView) {
    TdApi.ForumTopicInfo edited = getArgumentsStrict().editedTopic;
    isEdit = edited != null;
    isGeneral = isEdit && edited.isGeneral;
    if (isEdit) {
      name = originalName = edited.name;
      if (edited.icon != null) {
        color = edited.icon.color;
        customEmojiId = originalEmojiId = edited.icon.customEmojiId;
      }
    } else {
      name = getArgumentsStrict().initialName;
    }
    layoutManager = new GridLayoutManager(context, SPAN_COUNT);
    layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
      @Override
      public int getSpanSize (int position) {
        return isCell(items.get(position).type) ? 1 : SPAN_COUNT;
      }
    });
    recyclerView.setLayoutManager(layoutManager);
    recyclerView.setOverScrollMode(View.OVER_SCROLL_NEVER);
    rebuildItems();
    adapter = new IconsAdapter();
    recyclerView.setAdapter(adapter);
    setDoneIcon(R.drawable.baseline_check_24);
    updatePreview();
    if (isEdit) {
      loadEditedTopic(edited);
    }
    if (isGeneral) {
      return;
    }
    loadDefaultIcons();
    loadPremiumIcons();
  }

  @Override
  public void destroy () {
    super.destroy();
    if (suggestionsView != null) {
      suggestionsView.removeCallbacks(suggestRunnable);
    }
  }

  private static boolean isCell (int type) {
    return type == TYPE_CELL_NONE || type == TYPE_CELL_EMOJI || type == TYPE_CELL_PREMIUM || type == TYPE_CELL_FILLER;
  }

  private void rebuildItems () {
    items.clear();
    items.add(new Item(TYPE_PREVIEW_LABEL, 0, R.string.TopicPreviewLabel));
    items.add(new Item(TYPE_PREVIEW));
    items.add(new Item(TYPE_GAP));
    items.add(new Item(TYPE_NAME));
    if (isGeneral) {
      items.add(new Item(TYPE_GAP));
      items.add(new Item(TYPE_HINT, 0, R.string.TopicGeneralHint));
    } else {
      items.add(new Item(TYPE_GAP));
      items.add(new Item(TYPE_HEADER, 0, R.string.TopicColorLabel));
      items.add(new Item(TYPE_COLORS));
      if (isEdit) {
        items.add(new Item(TYPE_HINT, 0, R.string.TopicColorChosenOnce));
      }
      if (!isEdit) {
        items.add(new Item(TYPE_GAP));
        items.add(new Item(TYPE_HEADER, 0, R.string.TopicFirstMessageLabel));
        items.add(new Item(TYPE_FIRST_MESSAGE));
      }
      items.add(new Item(TYPE_GAP));
      items.add(new Item(TYPE_HEADER, 0, R.string.TopicSuggestedLabel));
      items.add(new Item(TYPE_SUGGESTIONS));
      items.add(new Item(TYPE_HEADER, 0, R.string.TopicIconsLabel));
      items.add(new Item(TYPE_CELL_NONE));
      for (int i = 0; i < emojis.size(); i++) {
        items.add(new Item(TYPE_CELL_EMOJI, i, 0));
      }
      addFillers(1 + emojis.size());
      if (!premiumEmojis.isEmpty()) {
        items.add(new Item(TYPE_HEADER, 1, R.string.TopicPremiumIconsLabel));
        for (int i = 0; i < premiumEmojis.size(); i++) {
          items.add(new Item(TYPE_CELL_PREMIUM, i, 0));
        }
        addFillers(premiumEmojis.size());
      }
    }
    items.add(new Item(TYPE_BOTTOM_PAD));
  }

  private void addFillers (int cellCount) {
    int remainder = cellCount % SPAN_COUNT;
    if (remainder != 0) {
      for (int i = remainder; i < SPAN_COUNT; i++) {
        items.add(new Item(TYPE_CELL_FILLER));
      }
    }
  }

  private void loadEditedTopic (TdApi.ForumTopicInfo edited) {
    tdlib.topics().requestTopic(new TdlibForumTopicManager.Key(edited.chatId, edited.forumTopicId), (topic, error) -> {
      if (error != null) {
        runOnUiThreadOptional(() -> UI.showError(error));
      } else {
        runOnUiThreadOptional(() -> {
          loadedTopic = topic;
          updatePreview();
        });
      }
    });
  }

  private void loadDefaultIcons () {
    tdlib.send(new TdApi.GetForumTopicDefaultIcons(), (stickers, error) -> {
      if (error != null) {
        runOnUiThreadOptional(() -> UI.showError(error));
      } else {
        runOnUiThreadOptional(() -> {
          for (TdApi.Sticker sticker : stickers.stickers) {
            if (sticker.fullType instanceof TdApi.StickerFullTypeCustomEmoji) {
              defaultStickers.add(sticker);
              emojis.add(newStickerObj(sticker));
            }
          }
          rebuildItems();
          adapter.notifyDataSetChanged();
          if (!StringUtils.isEmpty(name.trim())) {
            scheduleSuggestions(0);
          } else {
            applySuggestions(new ArrayList<>());
          }
        });
      }
    });
  }

  private void loadPremiumIcons () {
    tdlib.send(new TdApi.GetDefaultEmojiStatuses(), (statuses, error) -> {
      if (error != null) {
        runOnUiThreadOptional(() -> UI.showError(error));
        return;
      }
      long[] ids = statuses.customEmojiIds;
      if (ids.length > MAX_PREMIUM_ICONS) {
        long[] trimmed = new long[MAX_PREMIUM_ICONS];
        System.arraycopy(ids, 0, trimmed, 0, MAX_PREMIUM_ICONS);
        ids = trimmed;
      }
      if (ids.length == 0) {
        return;
      }
      tdlib.send(new TdApi.GetCustomEmojiStickers(ids), (stickers, stickersError) -> {
        if (stickersError != null) {
          runOnUiThreadOptional(() -> UI.showError(stickersError));
        } else {
          runOnUiThreadOptional(() -> {
            for (TdApi.Sticker sticker : stickers.stickers) {
              premiumEmojis.add(newStickerObj(sticker));
            }
            rebuildItems();
            adapter.notifyDataSetChanged();
          });
        }
      });
    });
  }

  private TGStickerObj newStickerObj (TdApi.Sticker sticker) {
    TGStickerObj obj = new TGStickerObj(tdlib, sticker, null, sticker.fullType);
    obj.setPreviewOptimizationMode(GifFile.OptimizationMode.EMOJI_PREVIEW);
    return obj;
  }

  private void scheduleSuggestions (long delayMs) {
    if (isGeneral || suggestionsView == null) {
      return;
    }
    suggestionsView.removeCallbacks(suggestRunnable);
    suggestionsView.postDelayed(suggestRunnable, delayMs);
  }

  private static String normalizeEmoji (String emoji) {
    return emoji.replace("️", "");
  }

  private void requestSuggestions () {
    final int requestId = ++suggestRequestId;
    String trimmed = name.trim();
    if (trimmed.isEmpty() || defaultStickers.isEmpty()) {
      applySuggestions(new ArrayList<>());
      return;
    }
    List<String> words = new ArrayList<>();
    for (String word : trimmed.split("\\s+")) {
      if (words.size() < MAX_SUGGEST_WORDS && !word.isEmpty()) {
        words.add(word);
      }
    }
    searchEmojisForWord(requestId, words, 0, new LinkedHashSet<>());
  }

  private void searchEmojisForWord (int requestId, List<String> words, int index, Set<String> found) {
    if (index >= words.size()) {
      runOnUiThreadOptional(() -> {
        if (requestId == suggestRequestId) {
          applySuggestions(matchDefaultIcons(found));
        }
      });
      return;
    }
    tdlib.send(new TdApi.SearchEmojis(words.get(index), U.getInputLanguages()), (keywords, error) -> {
      if (error != null) {
        runOnUiThreadOptional(() -> UI.showError(error));
        return;
      }
      for (String emoji : Td.findUniqueEmojis(keywords.emojiKeywords)) {
        found.add(normalizeEmoji(emoji));
      }
      searchEmojisForWord(requestId, words, index + 1, found);
    });
  }

  private List<TGStickerObj> matchDefaultIcons (Set<String> foundEmojis) {
    List<TGStickerObj> result = new ArrayList<>();
    for (String emoji : foundEmojis) {
      for (int i = 0; i < defaultStickers.size() && result.size() < MAX_SUGGESTIONS; i++) {
        TdApi.Sticker sticker = defaultStickers.get(i);
        if (emoji.equals(normalizeEmoji(sticker.emoji)) && !result.contains(emojis.get(i))) {
          result.add(emojis.get(i));
        }
      }
      if (result.size() >= MAX_SUGGESTIONS) {
        break;
      }
    }
    return result;
  }

  private void applySuggestions (List<TGStickerObj> matched) {
    suggestionsReady = true;
    suggestions.clear();
    suggestions.addAll(matched);
    refreshSuggestions();
  }

  private void refreshSuggestions () {
    if (suggestionsView != null) {
      int hint = StringUtils.isEmpty(name.trim()) ? R.string.TopicSuggestedEmpty : R.string.TopicSuggestedNone;
      suggestionsView.setContent(suggestions, hint);
    }
  }

  private TdApi.Message buildPreviewMessage () {
    TdApi.Message message = new TdApi.Message();
    message.chatId = getArgumentsStrict().chatId;
    message.senderId = new TdApi.MessageSenderUser(tdlib.myUserId());
    message.isOutgoing = true;
    message.date = (int) (System.currentTimeMillis() / 1000L);
    String first = firstMessage.trim();
    if (!isEdit && !first.isEmpty()) {
      message.content = new TdApi.MessageText(new TdApi.FormattedText(first, new TdApi.TextEntity[0]), null, null);
    } else {
      message.content = new TdApi.MessageForumTopicCreated(previewName(), false, buildIcon());
    }
    return message;
  }

  private String previewName () {
    String trimmed = name.trim();
    return trimmed.isEmpty() ? Lang.getString(R.string.NewTopicName) : trimmed;
  }

  private @Nullable TdApi.ForumTopicIcon buildIcon () {
    return isGeneral ? null : new TdApi.ForumTopicIcon(color, customEmojiId);
  }

  private TdApi.ForumTopic buildPreviewTopic () {
    Args args = getArgumentsStrict();
    TdApi.ForumTopicInfo base = args.editedTopic;
    TdApi.ForumTopicInfo info = new TdApi.ForumTopicInfo(
      args.chatId,
      base != null ? base.forumTopicId : 0,
      previewName(),
      buildIcon(),
      base != null ? base.creationDate : (int) (System.currentTimeMillis() / 1000L),
      new TdApi.MessageSenderUser(tdlib.myUserId()),
      isGeneral,
      true,
      base != null && base.isClosed,
      base != null && base.isHidden,
      false
    );
    TdApi.ForumTopic topic = new TdApi.ForumTopic();
    topic.info = info;
    if (loadedTopic != null) {
      topic.lastMessage = loadedTopic.lastMessage;
      topic.isPinned = loadedTopic.isPinned;
      topic.unreadCount = loadedTopic.unreadCount;
      topic.unreadMentionCount = loadedTopic.unreadMentionCount;
      topic.notificationSettings = loadedTopic.notificationSettings;
      topic.draftMessage = loadedTopic.draftMessage;
    } else {
      topic.lastMessage = buildPreviewMessage();
    }
    return topic;
  }

  private void updatePreview () {
    if (previewView == null) {
      return;
    }
    TdApi.ForumTopic topic = buildPreviewTopic();
    if (previewTopic == null) {
      previewTopic = new TGTopic(tdlib, topic);
      previewView.setTopic(previewTopic);
    } else {
      previewTopic.setTopic(topic);
      previewView.requestIcon();
      previewView.invalidate();
    }
  }

  private void updateIcons () {
    if (iconView != null) {
      iconView.setColor(color);
      iconView.setEmoji(customEmojiId, null);
      iconView.setLetter(name);
    }
    if (noneCell != null) {
      noneCell.topicIcon.setColor(color);
      noneCell.topicIcon.setLetter(name);
      noneCell.setChosen(customEmojiId == 0);
    }
    updatePreview();
  }

  private void updateDoneVisibility () {
    boolean changed = !isEdit || !name.trim().equals(originalName) || customEmojiId != originalEmojiId;
    setDoneVisible(!StringUtils.isEmpty(name.trim()) && changed);
  }

  private void setColor (int color) {
    if (isEdit || this.color == color) {
      return;
    }
    this.color = color;
    colorsView.invalidate();
    updateIcons();
  }

  private void onNameChanged (String newName) {
    name = newName;
    counterView.setText(Lang.getString(R.string.TopicNameCounter, newName.codePointCount(0, newName.length()), MAX_TOPIC_NAME_LENGTH));
    updateIcons();
    updateDoneVisibility();
    if (suggestionsReady || defaultStickers.isEmpty()) {
      scheduleSuggestions(SUGGEST_DEBOUNCE_MS);
    }
  }

  private void pickEmoji (@Nullable TGStickerObj sticker, @Nullable View anchor) {
    if (sticker != null && premiumEmojis.contains(sticker) && !tdlib.hasPremium()) {
      tdlib.ui().showPremiumAlert(this, anchor != null ? anchor : iconView, TdlibUi.PremiumFeature.CUSTOM_EMOJI);
      return;
    }
    long id = sticker != null ? sticker.getCustomEmojiId() : 0;
    customEmojiId = customEmojiId == id ? 0 : id;
    updateIcons();
    refreshChosen();
    updateDoneVisibility();
  }

  private void refreshChosen () {
    int firstCell = -1;
    for (int i = 0; i < items.size(); i++) {
      if (items.get(i).type == TYPE_CELL_EMOJI || items.get(i).type == TYPE_CELL_PREMIUM) {
        firstCell = i;
        break;
      }
    }
    if (firstCell != -1) {
      adapter.notifyItemRangeChanged(firstCell, items.size() - firstCell);
    }
    suggestionsView.refreshChosen();
  }

  @Override
  public void onBlur () {
    super.onBlur();
    hideSoftwareKeyboard();
  }

  @Override
  protected boolean onDoneClick () {
    String topicName = name.trim();
    if (topicName.isEmpty() || isDoneInProgress()) {
      return true;
    }
    Args args = getArgumentsStrict();
    final boolean allowed = isEdit ? tdlib.canEditTopic(args.editedTopic) : tdlib.canCreateTopics(args.chatId);
    if (!allowed) {
      UI.showToast(R.string.TopicActionNotAllowed, Toast.LENGTH_SHORT);
      return true;
    }
    setDoneInProgress(true);
    if (isEdit) {
      final List<TdApi.Function<?>> requests = new ArrayList<>();
      if (!topicName.equals(originalName) || customEmojiId != originalEmojiId) {
        requests.add(new TdApi.EditForumTopic(args.chatId, args.editedTopic.forumTopicId, topicName, customEmojiId != originalEmojiId, customEmojiId));
      }
      sendSequentially(requests, 0, () -> {
        setDoneInProgress(false);
        if (args.onDone != null) {
          args.onDone.run();
        }
        onSaveCompleted();
      });
    } else {
      final String first = firstMessage.trim();
      tdlib.send(new TdApi.CreateForumTopic(args.chatId, topicName, false, new TdApi.ForumTopicIcon(color, customEmojiId)), (info, error) -> tdlib.ui().post(() -> {
        if (!isDestroyed()) {
          setDoneInProgress(false);
        }
        if (error != null) {
          UI.showError(error);
        } else {
          onTopicCreated(args, info, first);
        }
      }));
    }
    return true;
  }

  private void sendSequentially (List<TdApi.Function<?>> requests, int index, Runnable onComplete) {
    if (index >= requests.size()) {
      onComplete.run();
      return;
    }
    tdlib.send(requests.get(index), (result, error) -> tdlib.ui().post(() -> {
      if (error != null) {
        if (!isDestroyed()) {
          setDoneInProgress(false);
        }
        UI.showError(error);
      } else if (!isDestroyed()) {
        sendSequentially(requests, index + 1, onComplete);
      }
    }));
  }

  private void onTopicCreated (Args args, TdApi.ForumTopicInfo info, String first) {
    TdApi.MessageTopic topicId = new TdApi.MessageTopicForum(info.forumTopicId);
    if (!first.isEmpty()) {
      TdApi.InputMessageText content = new TdApi.InputMessageText(new TdApi.FormattedText(first, new TdApi.TextEntity[0]), null, false);
      tdlib.send(new TdApi.SendMessage(args.chatId, topicId, null, null, null, content), (message, error) -> {
        if (error != null) {
          UI.showError(error);
        }
      });
    }
    if (args.onDone != null) {
      args.onDone.run();
    }
    if (isDestroyed()) {
      return;
    }
    hideSoftwareKeyboard();
    TdlibUi.ChatOpenParameters params = new TdlibUi.ChatOpenParameters()
      .keepStack()
      .messageTopic(topicId);
    tdlib.ui().openChat(this, args.chatId, params);
  }

  private static class Holder extends RecyclerView.ViewHolder {
    Holder (View itemView) {
      super(itemView);
    }
  }

  private class IconsAdapter extends RecyclerView.Adapter<Holder> {
    @Override
    public int getItemViewType (int position) {
      return items.get(position).type;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder (@NonNull ViewGroup parent, int viewType) {
      Context context = parent.getContext();
      switch (viewType) {
        case TYPE_PREVIEW_LABEL:
          return new Holder(createLabel(context, ColorId.textLight, false));
        case TYPE_PREVIEW:
          return new Holder(getPreviewView(context));
        case TYPE_NAME:
          return new Holder(getNameRow(context));
        case TYPE_GAP: {
          View gap = new View(context);
          gap.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(8f)));
          return new Holder(gap);
        }
        case TYPE_HEADER:
          return new Holder(createLabel(context, ColorId.textLink, true));
        case TYPE_COLORS:
          return new Holder(getColorsView(context));
        case TYPE_HINT:
          return new Holder(createHint(context));
        case TYPE_FIRST_MESSAGE:
          return new Holder(getFirstMessageRow(context));
        case TYPE_SUGGESTIONS:
          return new Holder(getSuggestionsView(context));
        case TYPE_CELL_NONE:
          return new Holder(getNoneCell(context));
        case TYPE_CELL_EMOJI:
        case TYPE_CELL_PREMIUM: {
          IconCell cell = new IconCell(context, false);
          cell.stickerView.setStickerMovementCallback(new EmojiClickCallback());
          return new Holder(cell);
        }
        case TYPE_CELL_FILLER: {
          View filler = new View(context);
          int size = cellSize();
          filler.setLayoutParams(new RecyclerView.LayoutParams(size, size));
          ViewSupport.setThemedBackground(filler, ColorId.filling, EditForumTopicController.this);
          return new Holder(filler);
        }
        default: {
          View pad = new View(context);
          pad.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(88f)));
          return new Holder(pad);
        }
      }
    }

    @Override
    public void onBindViewHolder (@NonNull Holder holder, int position) {
      Item item = items.get(position);
      View view = holder.itemView;
      switch (item.type) {
        case TYPE_PREVIEW_LABEL:
        case TYPE_HEADER:
          ((TextView) view).setText(Lang.getString(item.textRes));
          break;
        case TYPE_HINT:
          ((TextView) view).setText(Lang.getString(item.textRes));
          break;
        case TYPE_CELL_EMOJI: {
          TGStickerObj sticker = emojis.get(item.index);
          bindCell((IconCell) view, sticker, false);
          break;
        }
        case TYPE_CELL_PREMIUM: {
          TGStickerObj sticker = premiumEmojis.get(item.index);
          bindCell((IconCell) view, sticker, !tdlib.hasPremium());
          break;
        }
      }
    }

    private void bindCell (IconCell cell, TGStickerObj sticker, boolean locked) {
      cell.stickerView.setSticker(sticker);
      cell.setChosen(customEmojiId != 0 && sticker.getCustomEmojiId() == customEmojiId);
      cell.setLocked(locked);
    }

    @Override
    public void onViewAttachedToWindow (@NonNull Holder holder) {
      View view = holder.itemView;
      if (view instanceof IconCell) {
        ((IconCell) view).attach();
      } else if (view == previewView) {
        previewView.attach();
      } else if (view == suggestionsView) {
        suggestionsView.attach();
      }
    }

    @Override
    public void onViewDetachedFromWindow (@NonNull Holder holder) {
      View view = holder.itemView;
      if (view instanceof IconCell) {
        ((IconCell) view).detach();
      } else if (view == previewView) {
        previewView.detach();
      } else if (view == suggestionsView) {
        suggestionsView.detach();
      }
    }

    @Override
    public int getItemCount () {
      return items.size();
    }
  }

  private static int cellSize () {
    return Screen.currentWidth() / SPAN_COUNT;
  }

  private TextView createLabel (Context context, @ColorId int colorId, boolean medium) {
    TextView label = new NoScrollTextView(context);
    label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, medium ? 15f : 14f);
    label.setTypeface(medium ? Fonts.getRobotoMedium() : Fonts.getRobotoRegular());
    label.setPadding(Screen.dp(16f), medium ? Screen.dp(16f) : Screen.dp(12f), Screen.dp(16f), Screen.dp(8f));
    label.setGravity(Lang.gravity());
    label.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    label.setTextColor(Theme.getColor(colorId));
    addThemeTextColorListener(label, colorId);
    if (medium) {
      ViewSupport.setThemedBackground(label, ColorId.filling, this);
    }
    return label;
  }

  private TextView createHint (Context context) {
    TextView hint = new NoScrollTextView(context);
    hint.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
    hint.setTypeface(Fonts.getRobotoRegular());
    hint.setPadding(Screen.dp(16f), Screen.dp(4f), Screen.dp(16f), Screen.dp(16f));
    hint.setGravity(Lang.gravity());
    hint.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    hint.setTextColor(Theme.getColor(ColorId.textLight));
    addThemeTextColorListener(hint, ColorId.textLight);
    ViewSupport.setThemedBackground(hint, ColorId.filling, this);
    return hint;
  }

  private TopicView getPreviewView (Context context) {
    if (previewView == null) {
      previewView = new TopicView(context, tdlib);
      previewView.setEnabled(false);
      ViewSupport.setThemedBackground(previewView, ColorId.filling, this);
      updatePreview();
    } else if (previewView.getParent() instanceof ViewGroup) {
      ((ViewGroup) previewView.getParent()).removeView(previewView);
    }
    return previewView;
  }

  private IconCell getNoneCell (Context context) {
    if (noneCell == null) {
      noneCell = new IconCell(context, true);
      noneCell.topicIcon.setColor(color);
      noneCell.topicIcon.setLetter(name);
      noneCell.setChosen(customEmojiId == 0);
      noneCell.setOnClickListener(v -> pickEmoji(null, v));
    } else if (noneCell.getParent() instanceof ViewGroup) {
      ((ViewGroup) noneCell.getParent()).removeView(noneCell);
    }
    return noneCell;
  }

  private View getColorsView (Context context) {
    if (colorsView == null) {
      colorsView = new ColorsView(context);
    } else if (colorsView.getParent() instanceof ViewGroup) {
      ((ViewGroup) colorsView.getParent()).removeView(colorsView);
    }
    return colorsView;
  }

  private SuggestionsView getSuggestionsView (Context context) {
    if (suggestionsView == null) {
      suggestionsView = new SuggestionsView(context);
      refreshSuggestions();
    } else if (suggestionsView.getParent() instanceof ViewGroup) {
      ((ViewGroup) suggestionsView.getParent()).removeView(suggestionsView);
    }
    return suggestionsView;
  }

  private View getNameRow (Context context) {
    if (nameRow != null) {
      if (nameRow.getParent() instanceof ViewGroup) {
        ((ViewGroup) nameRow.getParent()).removeView(nameRow);
      }
      return nameRow;
    }
    LinearLayout row = new LinearLayout(context);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setPadding(Screen.dp(16f), Screen.dp(8f), Screen.dp(16f), Screen.dp(8f));
    row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    ViewSupport.setThemedBackground(row, ColorId.filling, this);

    iconView = new TopicIconView(context, tdlib, 14, 28f);
    iconView.setColor(color);
    iconView.setEmoji(customEmojiId, null);
    iconView.setLetter(isGeneral ? null : name);
    row.addView(iconView, new LinearLayout.LayoutParams(Screen.dp(64f), Screen.dp(64f)));

    FrameLayout inputWrap = new FrameLayout(context);
    MaterialEditTextGroup input = new MaterialEditTextGroup(context, tdlib);
    input.addThemeListeners(this);
    input.applyRtl(Lang.rtl());
    input.setHint(R.string.NewTopicName);
    input.setText(name);
    input.getEditText().setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    input.getEditText().setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_ACTION_DONE);
    input.getEditText().setOnEditorActionListener(new SimpleEditorActionListener(EditorInfo.IME_ACTION_DONE, this));
    input.getEditText().setFilters(new InputFilter[] {
      new CodePointCountFilter(MAX_TOPIC_NAME_LENGTH),
      new EmojiFilter(),
      new CharacterStyleFilter()
    });
    input.getEditText().addTextChangedListener(new TextWatcher() {
      @Override
      public void beforeTextChanged (CharSequence s, int start, int count, int after) { }

      @Override
      public void onTextChanged (CharSequence s, int start, int before, int count) { }

      @Override
      public void afterTextChanged (Editable s) {
        onNameChanged(s.toString());
      }
    });
    updateDoneVisibility();
    inputWrap.addView(input, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    counterView = new NoScrollTextView(context);
    counterView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f);
    counterView.setTypeface(Fonts.getRobotoRegular());
    counterView.setText(Lang.getString(R.string.TopicNameCounter, name.codePointCount(0, name.length()), MAX_TOPIC_NAME_LENGTH));
    counterView.setTextColor(Theme.getColor(ColorId.textLight));
    addThemeTextDecentColorListener(counterView);
    FrameLayout.LayoutParams counterParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, (Lang.rtl() ? Gravity.LEFT : Gravity.RIGHT) | Gravity.BOTTOM);
    counterParams.bottomMargin = Screen.dp(12f);
    counterParams.leftMargin = counterParams.rightMargin = Screen.dp(6f);
    inputWrap.addView(counterView, counterParams);

    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    params.leftMargin = Screen.dp(8f);
    row.addView(inputWrap, params);
    setLockFocusView(input.getEditText(), !isEdit);
    nameRow = row;
    return row;
  }

  private View getFirstMessageRow (Context context) {
    if (firstMessageRow != null) {
      if (firstMessageRow.getParent() instanceof ViewGroup) {
        ((ViewGroup) firstMessageRow.getParent()).removeView(firstMessageRow);
      }
      return firstMessageRow;
    }
    FrameLayout row = new FrameLayout(context);
    row.setPadding(Screen.dp(16f), 0, Screen.dp(16f), Screen.dp(8f));
    row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    ViewSupport.setThemedBackground(row, ColorId.filling, this);

    MaterialEditTextGroup input = new MaterialEditTextGroup(context, tdlib);
    input.addThemeListeners(this);
    input.applyRtl(Lang.rtl());
    input.setHint(R.string.TopicFirstMessageHint);
    input.setAlwaysActive(true);
    input.setText(firstMessage);
    input.getEditText().setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    input.getEditText().setSingleLine(false);
    input.getEditText().setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    input.getEditText().addTextChangedListener(new TextWatcher() {
      @Override
      public void beforeTextChanged (CharSequence s, int start, int count, int after) { }

      @Override
      public void onTextChanged (CharSequence s, int start, int before, int count) { }

      @Override
      public void afterTextChanged (Editable s) {
        firstMessage = s.toString();
        updatePreview();
      }
    });
    row.addView(input, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    firstMessageRow = row;
    return row;
  }

  private class IconCell extends FrameLayout {
    final @Nullable StickerSmallView stickerView;
    final @Nullable TopicIconView topicIcon;
    private boolean chosen, locked;

    IconCell (Context context, boolean none) {
      super(context);
      setWillNotDraw(false);
      int size = cellSize();
      setLayoutParams(new RecyclerView.LayoutParams(size, size));
      ViewSupport.setThemedBackground(this, ColorId.filling, EditForumTopicController.this);
      if (none) {
        stickerView = null;
        topicIcon = new TopicIconView(context, tdlib, 4, 14f);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(Screen.dp(30f), Screen.dp(30f), Gravity.CENTER);
        addView(topicIcon, params);
      } else {
        topicIcon = null;
        stickerView = new StickerSmallView(context, Screen.dp(6f));
        stickerView.init(tdlib);
        addView(stickerView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
      }
    }

    void setChosen (boolean chosen) {
      if (this.chosen != chosen) {
        this.chosen = chosen;
        if (stickerView != null) {
          stickerView.setChosen(chosen);
        }
        invalidate();
      }
    }

    void setLocked (boolean locked) {
      if (this.locked != locked) {
        this.locked = locked;
        invalidate();
      }
    }

    void attach () {
      if (stickerView != null) {
        stickerView.attach();
      }
    }

    void detach () {
      if (stickerView != null) {
        stickerView.detach();
      }
    }

    @Override
    public boolean onInterceptTouchEvent (MotionEvent e) {
      return topicIcon != null;
    }

    @Override
    protected void dispatchDraw (Canvas c) {
      if (topicIcon != null && chosen) {
        float cx = getMeasuredWidth() / 2f, cy = getMeasuredHeight() / 2f;
        c.drawCircle(cx, cy, Screen.dp(19f), Paints.strokeBigPaint(Theme.getColor(ColorId.fillingPositive)));
      }
      super.dispatchDraw(c);
      if (locked) {
        Drawable lock = Drawables.get(R.drawable.baseline_lock_14);
        Drawables.draw(c, lock, getMeasuredWidth() - lock.getMinimumWidth() - Screen.dp(6f), getMeasuredHeight() - lock.getMinimumHeight() - Screen.dp(6f), PorterDuffPaint.get(ColorId.iconLight));
      }
    }
  }

  private class SuggestionsView extends FrameLayout {
    private final LinearLayout chipRow;
    private final TextView hintView;
    private final List<StickerSmallView> chips = new ArrayList<>();
    private final List<TGStickerObj> chipStickers = new ArrayList<>();
    private boolean attached;

    SuggestionsView (Context context) {
      super(context);
      setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
      setPadding(Screen.dp(16f), 0, Screen.dp(16f), Screen.dp(8f));
      ViewSupport.setThemedBackground(this, ColorId.filling, EditForumTopicController.this);

      chipRow = new LinearLayout(context);
      chipRow.setOrientation(LinearLayout.HORIZONTAL);
      addView(chipRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Screen.dp(48f)));

      hintView = new NoScrollTextView(context);
      hintView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f);
      hintView.setTypeface(Fonts.getRobotoRegular());
      hintView.setGravity(Gravity.CENTER_VERTICAL | Lang.gravity());
      hintView.setTextColor(Theme.getColor(ColorId.textLight));
      addThemeTextColorListener(hintView, ColorId.textLight);
      addView(hintView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(48f)));
    }

    void setContent (List<TGStickerObj> stickers, int hintRes) {
      for (StickerSmallView chip : chips) {
        if (attached) {
          chip.detach();
        }
      }
      chips.clear();
      chipStickers.clear();
      chipRow.removeAllViews();
      boolean empty = stickers.isEmpty();
      chipRow.setVisibility(empty ? GONE : VISIBLE);
      hintView.setVisibility(empty ? VISIBLE : GONE);
      if (empty) {
        hintView.setText(Lang.getString(hintRes));
        return;
      }
      int chipSize = Screen.dp(44f);
      for (TGStickerObj sticker : stickers) {
        StickerSmallView chip = new StickerSmallView(getContext(), Screen.dp(8f));
        chip.init(tdlib);
        chip.setStickerMovementCallback(new EmojiClickCallback());
        chip.setSticker(sticker);
        chip.setChosen(customEmojiId != 0 && sticker.getCustomEmojiId() == customEmojiId);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(chipSize, chipSize);
        params.rightMargin = Screen.dp(8f);
        chipRow.addView(chip, params);
        chips.add(chip);
        chipStickers.add(sticker);
        if (attached) {
          chip.attach();
        }
      }
    }

    void refreshChosen () {
      for (int i = 0; i < chips.size(); i++) {
        chips.get(i).setChosen(customEmojiId != 0 && chipStickers.get(i).getCustomEmojiId() == customEmojiId);
      }
    }

    void attach () {
      attached = true;
      for (StickerSmallView chip : chips) {
        chip.attach();
      }
    }

    void detach () {
      attached = false;
      for (StickerSmallView chip : chips) {
        chip.detach();
      }
    }
  }

  private class ColorsView extends View {
    ColorsView (Context context) {
      super(context);
      setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Screen.dp(56f)));
      ViewSupport.setThemedBackground(this, ColorId.filling, EditForumTopicController.this);
      setAlpha(isEdit ? .4f : 1f);
    }

    private float slotWidth () {
      return getMeasuredWidth() / (float) TGTopic.ICON_COLOR_IDS.length;
    }

    @Override
    protected void onDraw (Canvas c) {
      float slot = slotWidth();
      float radius = Screen.dp(14f);
      float cy = getMeasuredHeight() / 2f;
      for (int i = 0; i < TGTopic.ICON_COLOR_IDS.length; i++) {
        float cx = slot * i + slot / 2f;
        int paletteColor = TGTopic.iconColorAt(i);
        c.drawCircle(cx, cy, radius, Paints.fillingPaint(ColorUtils.color(255, paletteColor)));
        if (paletteColor == color) {
          Paint ring = Paints.strokeBigPaint(Theme.getColor(ColorId.text));
          c.drawCircle(cx, cy, radius + Screen.dp(4f), ring);
        }
      }
    }

    @Override
    public boolean onTouchEvent (MotionEvent e) {
      if (isEdit) {
        return false;
      }
      if (e.getAction() == MotionEvent.ACTION_UP) {
        int index = Math.max(0, Math.min(TGTopic.ICON_COLOR_IDS.length - 1, (int) (e.getX() / slotWidth())));
        setColor(TGTopic.iconColorAt(index));
        performClick();
      }
      return e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_UP;
    }
  }

  private class EmojiClickCallback implements StickerSmallView.StickerMovementCallback {
    @Override
    public boolean onStickerClick (StickerSmallView view, View clickView, TGStickerObj sticker, boolean isMenuClick, TdApi.MessageSendOptions sendOptions) {
      pickEmoji(sticker, view);
      return true;
    }

    @Override
    public boolean onStickerLongClick (StickerSmallView view, TGStickerObj sticker) {
      return true;
    }

    @Override
    public long getStickerOutputChatId () {
      return 0;
    }

    @Override
    public void setStickerPressed (StickerSmallView view, TGStickerObj sticker, boolean isPressed) { }

    @Override
    public boolean canFindChildViewUnder (StickerSmallView view, int recyclerX, int recyclerY) {
      return false;
    }

    @Override
    public boolean needsLongDelay (StickerSmallView view) {
      return false;
    }

    @Override
    public int getStickersListTop () {
      return 0;
    }

    @Override
    public int getViewportHeight () {
      return 0;
    }
  }
}
