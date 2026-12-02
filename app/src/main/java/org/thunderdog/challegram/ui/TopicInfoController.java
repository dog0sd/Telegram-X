package org.thunderdog.challegram.ui;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.R;
import org.thunderdog.challegram.component.base.SettingView;
import org.thunderdog.challegram.core.Lang;
import org.thunderdog.challegram.data.TD;
import org.thunderdog.challegram.data.TGTopic;
import org.thunderdog.challegram.data.TopicActions;
import org.thunderdog.challegram.navigation.HeaderView;
import org.thunderdog.challegram.navigation.Menu;
import org.thunderdog.challegram.navigation.MoreDelegate;
import org.thunderdog.challegram.navigation.ViewController;
import org.thunderdog.challegram.navigation.ViewPagerHeaderViewCompact;
import org.thunderdog.challegram.navigation.ViewPagerTopView;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.telegram.TdlibForumTopicManager;
import org.thunderdog.challegram.theme.ColorId;
import org.thunderdog.challegram.theme.Theme;
import org.thunderdog.challegram.tool.Fonts;
import org.thunderdog.challegram.support.ViewSupport;
import org.thunderdog.challegram.tool.Screen;
import org.thunderdog.challegram.tool.UI;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.util.StringList;
import org.thunderdog.challegram.v.CustomRecyclerView;
import org.thunderdog.challegram.widget.NoScrollTextView;
import org.thunderdog.challegram.widget.TopicIconView;
import org.thunderdog.challegram.widget.ViewControllerPagerAdapter;
import org.thunderdog.challegram.widget.ViewPager;
import org.thunderdog.challegram.widget.rtl.RtlViewPager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import me.vkryl.android.widget.FrameLayoutFix;
import me.vkryl.core.StringUtils;
import me.vkryl.core.collection.IntList;

public class TopicInfoController extends RecyclerViewController<TopicInfoController.Args> implements View.OnClickListener, Menu, MoreDelegate, TdlibForumTopicManager.Observer, ViewPager.OnPageChangeListener, ViewPagerTopView.OnItemClickListener, ViewControllerPagerAdapter.ControllerProvider {
  public static class Args {
    public final long chatId;
    public final int forumTopicId;

    public Args (long chatId, int forumTopicId) {
      this.chatId = chatId;
      this.forumTopicId = forumTopicId;
    }
  }

  private SettingsAdapter adapter;
  private TdApi.ForumTopic topic;
  private TdlibForumTopicManager.Key key;

  private TopicIconView iconView;
  private TextView titleView, subtitleView;

  private final List<SharedBaseController<?>> mediaControllers = new ArrayList<>(3);
  private TdApi.SearchMessagesFilter[] mediaFilters;
  private NestedScrollView scrollView;
  private RtlViewPager pager;
  private ViewControllerPagerAdapter pagerAdapter;
  private ViewPagerHeaderViewCompact tabsView;
  private int tabsHeight;

  private int knownMuteFor;
  private boolean isLinkRequested;
  private long mutedUntilUnix;

  public TopicInfoController (Context context, Tdlib tdlib) {
    super(context, tdlib);
  }

  @Override
  public int getId () {
    return R.id.controller_topicInfo;
  }

  @Override
  public CharSequence getName () {
    return Lang.getString(R.string.TopicInfo);
  }

  @Override
  protected boolean needRecyclerBottomInset () {
    return false;
  }

  @Override
  public View getViewForApplyingOffsets () {
    return scrollView != null ? scrollView : super.getViewForApplyingOffsets();
  }

  @Override
  protected void onBottomInsetChanged (int extraBottomInset, int extraBottomInsetWithoutIme, boolean isImeInset) {
    super.onBottomInsetChanged(extraBottomInset, extraBottomInsetWithoutIme, isImeInset);
    for (SharedBaseController<?> controller : mediaControllers) {
      controller.setBottomInset(extraBottomInset, extraBottomInsetWithoutIme);
    }
  }

  @Override
  protected View onCreateView (Context context) {
    final FrameLayout wrap = (FrameLayout) super.onCreateView(context);
    final CustomRecyclerView infoList = getRecyclerView();
    wrap.removeView(infoList);
    infoList.setNestedScrollingEnabled(false);
    infoList.setOverScrollMode(View.OVER_SCROLL_NEVER);

    tabsHeight = SettingHolder.measureHeightForType(ListItem.TYPE_FAKE_PAGER_TOPVIEW);
    fillMediaControllers();

    tabsView = new ViewPagerHeaderViewCompact(context);
    ViewSupport.setThemedBackground(tabsView, ColorId.filling, this);
    ViewPagerTopView topView = tabsView.getTopView();
    topView.setUseDarkBackground();
    topView.setOnItemClickListener(this);
    topView.setSelectionColorId(ColorId.profileSectionActive);
    topView.setTextFromToColorId(ColorId.textLight, ColorId.profileSectionActiveContent);
    topView.setShowLabelOnActiveOnly(!Settings.instance().needReduceMotion());
    addThemeInvalidateListener(topView);
    tabsView.getRecyclerView().setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    topView.setLayoutParams(FrameLayoutFix.newParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
    List<ViewPagerTopView.Item> tabs = new ArrayList<>(mediaControllers.size());
    for (SharedBaseController<?> controller : mediaControllers) {
      tabs.add(newTabItem(controller));
    }
    topView.setItems(tabs);

    pager = new RtlViewPager(context);
    pager.setOverScrollMode(View.OVER_SCROLL_NEVER);
    pager.addOnPageChangeListener(this);
    pager.setAdapter(pagerAdapter = new ViewControllerPagerAdapter(this));

    final LinearLayout content = new LinearLayout(context);
    content.setOrientation(LinearLayout.VERTICAL);
    content.addView(infoList, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    content.addView(tabsView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, tabsHeight));
    content.addView(pager, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));

    scrollView = new NestedScrollView(context) {
      @Override
      protected void onSizeChanged (int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        final ViewGroup.LayoutParams params = pager.getLayoutParams();
        final int pagerHeight = Math.max(0, h - tabsHeight);
        if (params.height != pagerHeight) {
          params.height = pagerHeight;
          pager.setLayoutParams(params);
        }
      }
    };
    scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
    scrollView.addView(content, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    wrap.addView(scrollView, 0, FrameLayoutFix.newParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    return wrap;
  }

  private void fillMediaControllers () {
    mediaFilters = ProfileController.getFiltersOrder();
    for (TdApi.SearchMessagesFilter filter : mediaFilters) {
      if (ProfileController.isSyncTab(filter)) {
        mediaControllers.add(SharedBaseController.valueOf(context, tdlib, filter));
      } else {
        requestMediaCount(filter, true);
      }
    }
  }

  private void requestMediaCount (TdApi.SearchMessagesFilter filter, boolean returnLocal) {
    final Args args = getArgumentsStrict();
    tdlib.send(new TdApi.GetChatMessageCount(args.chatId, new TdApi.MessageTopicForum(args.forumTopicId), filter, returnLocal), (messageCount, error) -> {
      if (error != null) {
        Log.e("TDLib error getMessageCount chatId:%d, topicId:%d, filter:%s, returnLocal:%b: %s", args.chatId, args.forumTopicId, filter, returnLocal, TD.toErrorString(error));
      }
      final int count = error != null ? -1 : messageCount.count;
      if (count > 0) {
        runOnUiThreadOptional(() -> addMediaTab(filter));
      } else if (count == -1 && returnLocal) {
        requestMediaCount(filter, false);
      }
    });
  }

  private int indexOfMediaController (@TdApi.SearchMessagesFilter.Constructors int filterConstructor) {
    for (int i = 0; i < mediaControllers.size(); i++) {
      if (mediaControllers.get(i).provideSearchFilter().getConstructor() == filterConstructor) {
        return i;
      }
    }
    return -1;
  }

  private void addMediaTab (TdApi.SearchMessagesFilter filter) {
    if (indexOfMediaController(filter.getConstructor()) != -1) {
      return;
    }
    int index = 0;
    for (TdApi.SearchMessagesFilter lookupFilter : mediaFilters) {
      if (lookupFilter.getConstructor() == filter.getConstructor()) {
        break;
      }
      if (indexOfMediaController(lookupFilter.getConstructor()) != -1) {
        index++;
      }
    }
    final SharedBaseController<?> controller = SharedBaseController.valueOf(context, tdlib, filter);
    mediaControllers.add(index, controller);
    pagerAdapter.notifyItemInserted(index);
    tabsView.getTopView().addItemAtIndex(newTabItem(controller), index);
    pagerAdapter.notifyDataSetChanged();
  }

  private static ViewPagerTopView.Item newTabItem (SharedBaseController<?> controller) {
    return new ViewPagerTopView.Item(Lang.uppercase(controller.getName().toString()), controller.getIcon(), null);
  }

  @Override
  public int getControllerCount () {
    return mediaControllers.size();
  }

  @Override
  public ViewController<?> createControllerForPosition (int position) {
    final SharedBaseController<?> controller = mediaControllers.get(position);
    if (!controller.isPrepared()) {
      controller.setPrepared();
      controller.setArguments(new SharedBaseController.Args(getArgumentsStrict().chatId, new TdApi.MessageTopicForum(getArgumentsStrict().forumTopicId)));
      controller.bindThemeListeners(this);
      controller.setBottomInset(extraBottomInset, extraBottomInsetWithoutIme);
    }
    return controller;
  }

  @Override
  public void onPrepareToShow (int position, ViewController<?> controller) { }

  @Override
  public void onAfterHide (int position, ViewController<?> controller) { }

  @Override
  public void onPageScrolled (int position, float positionOffset, int positionOffsetPixels) {
    tabsView.getTopView().setSelectionFactor(position + ViewPager.clampPositionOffset(positionOffset));
  }

  @Override
  public void onPageSelected (int position) { }

  @Override
  public void onPageScrollStateChanged (int state) {
    if (state != ViewPager.SCROLL_STATE_SETTLING) {
      tabsView.getTopView().resetFromTo();
    }
  }

  @Override
  public void onPagerItemClick (int index) {
    if (pager.getCurrentItem() != index) {
      tabsView.getTopView().setFromTo(pager.getCurrentItem(), index);
      pager.setCurrentItem(index, true);
    }
  }

  @Override
  protected void onCreateView (Context context, CustomRecyclerView recyclerView) {
    adapter = new SettingsAdapter(this) {
      @Override
      protected SettingHolder initCustom (ViewGroup parent) {
        return new SettingHolder(createHeader(parent.getContext()));
      }

      @Override
      protected void setCustom (ListItem item, SettingHolder holder, int position) {
        bindHeader();
      }

      @Override
      protected void setValuedSetting (ListItem item, SettingView view, boolean isUpdate) {
        view.setData(item.getStringValue());
        if (item.getViewType() == ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER) {
          view.getToggler().setRadioEnabled(item.isSelected(), isUpdate);
        } else {
          bindShareButton(item, view);
        }
      }
    };
    recyclerView.setLayoutManager(new LinearLayoutManager(context, RecyclerView.VERTICAL, false));
    recyclerView.setAdapter(adapter);

    key = new TdlibForumTopicManager.Key(getArgumentsStrict().chatId, getArgumentsStrict().forumTopicId);
    TdlibForumTopicManager.Entry entry = tdlib.topics().findAndObserve(key, this);
    if (entry != null && entry.value != null) {
      topic = entry.value;
      buildItems();
    }
  }

  @Override
  public void destroy () {
    super.destroy();
    if (key != null) {
      tdlib.topics().stopObserving(key, this);
    }
    if (pagerAdapter != null) {
      pagerAdapter.performDestroy();
    }
  }

  private View createHeader (Context context) {
    LinearLayout layout = new LinearLayout(context);
    layout.setOrientation(LinearLayout.HORIZONTAL);
    layout.setGravity(Gravity.CENTER_VERTICAL);
    layout.setPadding(Screen.dp(16f), Screen.dp(8f), Screen.dp(16f), Screen.dp(20f));
    layout.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    layout.setBackgroundColor(Theme.getColor(ColorId.headerBackground));
    addThemeBackgroundColorListener(layout, ColorId.headerBackground);

    iconView = new TopicIconView(context, tdlib, 16, 40f);
    layout.addView(iconView, new LinearLayout.LayoutParams(Screen.dp(72f), Screen.dp(72f)));

    LinearLayout texts = new LinearLayout(context);
    texts.setOrientation(LinearLayout.VERTICAL);
    LinearLayout.LayoutParams textsParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    textsParams.setMarginStart(Screen.dp(16f));
    layout.addView(texts, textsParams);

    titleView = new NoScrollTextView(context);
    titleView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 22f);
    titleView.setTypeface(Fonts.getRobotoMedium());
    titleView.setGravity(Lang.gravity());
    titleView.setSingleLine(true);
    titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
    titleView.setTextColor(Theme.getColor(ColorId.headerText));
    addThemeTextColorListener(titleView, ColorId.headerText);
    iconView.setOnClickListener(v -> openEditor());
    titleView.setOnClickListener(v -> openEditor());
    texts.addView(titleView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    subtitleView = new NoScrollTextView(context);
    subtitleView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 15f);
    subtitleView.setGravity(Lang.gravity());
    subtitleView.setSingleLine(true);
    subtitleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
    subtitleView.setAlpha(.7f);
    subtitleView.setTextColor(Theme.getColor(ColorId.headerText));
    addThemeTextColorListener(subtitleView, ColorId.headerText);
    LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    subtitleParams.topMargin = Screen.dp(2f);
    texts.addView(subtitleView, subtitleParams);
    return layout;
  }

  private void bindHeader () {
    if (topic == null || iconView == null) {
      return;
    }
    TdApi.ForumTopicInfo info = topic.info;
    iconView.setBackgroundVisible(false);
    iconView.setEmoji(info.icon != null ? info.icon.customEmojiId : 0, null);
    titleView.setText(info.name);
    String forumTitle = tdlib.chatTitle(info.chatId);
    String subtitle = Lang.getString(info.isGeneral ? R.string.TopicGeneralInChat : R.string.TopicInChat, forumTitle);
    subtitleView.setText(info.isClosed ? Lang.getString(R.string.TopicClosedInChat, subtitle) : subtitle);
  }

  private void bindShareButton (ListItem item, SettingView view) {
    final boolean isLink = item.getId() == R.id.btn_topicLink;
    ImageView button = view.findViewById(R.id.btn_share);
    if (button == null) {
      if (!isLink) {
        return;
      }
      button = new ImageView(view.getContext());
      button.setId(R.id.btn_share);
      button.setScaleType(ImageView.ScaleType.CENTER);
      button.setImageResource(R.drawable.baseline_share_24);
      button.setColorFilter(new PorterDuffColorFilter(Theme.getColor(ColorId.icon), PorterDuff.Mode.SRC_IN));
      addThemeFilterListener(button, ColorId.icon);
      button.setOnClickListener(v -> performAction(R.id.btn_shareLink));
      button.setLayoutParams(FrameLayoutFix.newParams(Screen.dp(56f), ViewGroup.LayoutParams.MATCH_PARENT, (Lang.rtl() ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL));
      view.addView(button);
    }
    button.setVisibility(isLink ? View.VISIBLE : View.GONE);
  }

  private boolean canEdit () {
    return topic != null && tdlib.canEditTopic(topic.info);
  }

  private void openEditor () {
    if (!canEdit()) {
      return;
    }
    EditForumTopicController controller = new EditForumTopicController(context, tdlib);
    controller.setArguments(new EditForumTopicController.Args(topic.info.chatId, null, topic.info));
    navigateTo(controller);
  }

  private @Nullable String topicLink () {
    if (topic == null || !TopicActions.isAvailable(tdlib, topic, R.id.btn_copyLink)) {
      return null;
    }
    TdApi.MessageLink link = tdlib.topics().cachedTopicLink(key);
    if (link != null) {
      return link.link;
    }
    if (!isLinkRequested) {
      isLinkRequested = true;
      tdlib.topics().requestTopicLink(key, (result, error) -> runOnUiThreadOptional(() -> {
        if (error != null) {
          UI.showError(error);
        } else if (topic != null) {
          buildItems();
        }
      }));
    }
    return null;
  }

  private void performAction (int id) {
    if (topic != null) {
      TopicActions.perform(this, topic, id, null);
    }
  }

  private String notificationsHint () {
    TdApi.ChatNotificationSettings settings = topic.notificationSettings;
    if (!tdlib.isForumTopicMuted(topic.info.chatId, topic)) {
      knownMuteFor = 0;
      return Lang.getString(R.string.TopicNotificationsOn);
    }
    if (settings != null && !settings.useDefaultMuteFor && settings.muteFor > 0 && !TD.isMutedForever(settings.muteFor)) {
      if (knownMuteFor != settings.muteFor) {
        knownMuteFor = settings.muteFor;
        mutedUntilUnix = tdlib.currentTime(TimeUnit.SECONDS) + settings.muteFor;
      }
      return Lang.getString(R.string.TopicMutedUntil, Lang.getUntilDate(mutedUntilUnix, TimeUnit.SECONDS));
    }
    knownMuteFor = 0;
    return Lang.getString(R.string.TopicNotificationsMuted);
  }

  private List<ListItem> itemsCache;
  private String structureSignature;
  private String headerSignature;
  private List<String> contentSignatures;

  private void buildItems () {
    TdApi.ForumTopicInfo info = topic.info;
    final boolean muted = tdlib.isForumTopicMuted(info.chatId, topic);
    List<ListItem> items = new ArrayList<>();
    items.add(new ListItem(ListItem.TYPE_CUSTOM_SINGLE));
    items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
    String topicLink = topicLink();
    if (!StringUtils.isEmpty(topicLink)) {
      items.add(new ListItem(ListItem.TYPE_INFO_SETTING, R.id.btn_topicLink, R.drawable.baseline_link_24, R.string.TopicLinkHint)
        .setStringValue(topicLink));
    }
    items.add(new ListItem(ListItem.TYPE_INFO_SETTING, R.id.btn_openForum, R.drawable.baseline_forum_24, R.string.TopicForum)
      .setStringValue(tdlib.chatTitle(info.chatId)));
    if (info.creatorId != null) {
      items.add(new ListItem(ListItem.TYPE_INFO_SETTING, R.id.btn_topicCreator, R.drawable.baseline_person_24,
        Lang.getString(R.string.TopicCreatedOn, Lang.dateYearFull(info.creationDate, TimeUnit.SECONDS)))
        .setStringValue(tdlib.senderName(info.creatorId)));
    }
    items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
    items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
    items.add(new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER, R.id.btn_notifications,
      muted ? R.drawable.baseline_notifications_off_24 : R.drawable.baseline_notifications_24, R.string.Notifications)
      .setSelected(!muted).setStringValue(notificationsHint()));
    items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
    boolean canPin = TopicActions.isAvailable(tdlib, topic, R.id.btn_pinUnpinChat);
    boolean canClose = TopicActions.isAvailable(tdlib, topic, R.id.btn_toggleTopicClosed);
    boolean canHideGeneral = TopicActions.isAvailable(tdlib, topic, R.id.btn_toggleGeneralHidden);
    if (canPin || canClose || canHideGeneral) {
      items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
      if (canPin) {
        items.add(new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER, R.id.btn_pinUnpinChat, R.drawable.deproko_baseline_pin_24, R.string.TopicPin)
          .setSelected(topic.isPinned)
          .setStringValue(Lang.getString(topic.isPinned ? R.string.TopicPinOnHint : R.string.TopicPinOffHint)));
      }
      if (canClose) {
        items.add(new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER, R.id.btn_toggleTopicClosed, R.drawable.baseline_lock_24, R.string.CloseTopic)
          .setSelected(info.isClosed)
          .setStringValue(Lang.getString(info.isClosed ? R.string.TopicClosedOnHint : R.string.TopicClosedOffHint)));
      }
      if (canHideGeneral) {
        items.add(new ListItem(ListItem.TYPE_VALUED_SETTING_COMPACT_WITH_TOGGLER, R.id.btn_toggleGeneralHidden, R.drawable.baseline_visibility_24, R.string.ShowGeneralTopic)
          .setSelected(!info.isHidden)
          .setStringValue(Lang.getString(R.string.GeneralTopicHiddenHint)));
      }
      items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
    }
    if (TopicActions.isAvailable(tdlib, topic, R.id.btn_delete)) {
      items.add(new ListItem(ListItem.TYPE_SHADOW_TOP));
      items.add(new ListItem(ListItem.TYPE_SETTING, R.id.btn_delete, R.drawable.baseline_delete_24, R.string.DeleteTopic)
        .setTextColorId(ColorId.textNegative));
      items.add(new ListItem(ListItem.TYPE_SHADOW_BOTTOM));
    }

    StringBuilder structure = new StringBuilder();
    List<String> contents = new ArrayList<>(items.size());
    for (ListItem item : items) {
      structure.append(item.getViewType()).append(':').append(item.getId()).append(',');
      contents.add(item.getString() + "\u0000" + item.getStringValue() + "\u0000" + item.isSelected() + "\u0000" + item.getIconResource());
    }
    String signature = structure.toString();
    String headerContent = info.name + "\u0000" + info.isClosed + "\u0000" + info.isGeneral + "\u0000" + tdlib.chatTitle(info.chatId) + "\u0000"
      + (info.icon != null ? info.icon.color + ":" + info.icon.customEmojiId : "");
    if (signature.equals(structureSignature) && itemsCache != null) {
      if (!headerContent.equals(headerSignature)) {
        bindHeader();
      }
      for (int i = 0; i < items.size(); i++) {
        if (items.get(i).getViewType() == ListItem.TYPE_CUSTOM_SINGLE || contents.get(i).equals(contentSignatures.get(i))) {
          continue;
        }
        adapter.getItems().set(i, items.get(i));
        adapter.updateValuedSettingByPosition(i);
      }
    } else {
      structureSignature = signature;
      adapter.setItems(items, false);
    }
    headerSignature = headerContent;
    contentSignatures = contents;
    itemsCache = items;
  }

  @Override
  public void onClick (View v) {
    if (topic == null) {
      return;
    }
    final int id = v.getId();
    if (id == R.id.btn_openForum) {
      tdlib.ui().openChatProfile(this, topic.info.chatId, null, null);
    } else if (id == R.id.btn_topicLink) {
      performAction(R.id.btn_copyLink);
    } else if (id == R.id.btn_notifications) {
      tdlib.ui().toggleTopicMute(this, topic.info.chatId, topic.info.forumTopicId);
    } else if (id == R.id.btn_pinUnpinChat || id == R.id.btn_toggleTopicClosed || id == R.id.btn_toggleGeneralHidden || id == R.id.btn_delete) {
      performAction(id);
    }
  }

  // Menu

  @Override
  protected int getMenuId () {
    return R.id.menu_topicInfo;
  }

  @Override
  public void fillMenuItems (int id, HeaderView header, LinearLayout menu) {
    if (id == R.id.menu_topicInfo) {
      header.addMoreButton(menu, this);
    }
  }

  @Override
  public void onMenuItemPressed (int id, View view) {
    if (topic == null) {
      return;
    }
    if (id == R.id.menu_btn_more) {
      List<TopicActions.Action> actions = TopicActions.actions(tdlib, topic, TopicActions.CONTEXT_INFO);
      if (!actions.isEmpty()) {
        IntList ids = new IntList(actions.size());
        StringList strings = new StringList(actions.size());
        IntList icons = new IntList(actions.size());
        TopicActions.fill(actions, ids, icons, strings);
        showMore(ids.get(), strings.get(), icons.get(), 0);
      }
    } else if (TopicActions.isTopicAction(id)) {
      performAction(id);
    }
  }

  @Override
  public void onMoreItemPressed (int id) {
    onMenuItemPressed(id, null);
  }

  // Updates

  private void reload () {
    TdlibForumTopicManager.Entry entry = tdlib.topics().findOrRequest(key, null);
    if (entry != null && entry.value != null) {
      runOnUiThreadOptional(() -> {
        topic = entry.value;
        buildItems();
      });
    }
  }

  @Override
  public void onTopicFound (TdlibForumTopicManager.Key key, TdApi.ForumTopic topic, boolean inPlace) {
    runOnUiThreadOptional(() -> {
      this.topic = topic;
      buildItems();
    });
  }

  @Override
  public void onTopicLoadFailed (TdlibForumTopicManager.Key key, TdApi.Error error) {
    runOnUiThreadOptional(() -> UI.showError(error));
  }

  @Override
  public void onTopicUpdated (TdlibForumTopicManager.Key key, TdApi.ForumTopic topic) {
    onTopicFound(key, topic, true);
  }

  @Override
  public void onTopicInfoUpdated (TdlibForumTopicManager.Key key, TdApi.ForumTopicInfo topicInfo) {
    reload();
  }
}
