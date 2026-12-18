package com.livemonitor.app;

import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import android.util.LruCache;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Remote Oracle/Tailscale status and recording browser. Network work never runs on the UI thread. */
public class ServerRecordingsActivity extends AppCompatActivity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<ServerRecordingGrouper.Group> recordings = new ArrayList<>();
    private TextView statusView, diskView, diskPercentView, errorView, emptyView, subtitleView;
    private EditText urlInput;
    private LinearLayout channelContainer, recordingContainer;
    private StorageGaugeView diskGauge;
    private Button monitoringSectionButton, recordedFilesSectionButton;
    private int selectedSection;
    private static final int SECTION_MONITORING = 0;
    private static final int SECTION_RECORDED_FILES = 1;
    private boolean visible;
    private final LruCache<String, Bitmap> thumbnailCache = new LruCache<>(40);
    private final Map<String, Long> failedThumbnailKeys = java.util.Collections.synchronizedMap(new HashMap<>());
    private final Set<String> loadingThumbnailKeys = java.util.Collections.synchronizedSet(new HashSet<>());
    private final Runnable poll = new Runnable() { @Override public void run() {
        if (visible) { refresh(); handler.postDelayed(this, 20_000L); }
    }};

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        selectedSection = SECTION_MONITORING;
        setTitle("Home"); setContentView(AppChrome.wrapWithBottomNav(this, buildView(), R.id.nav_server));
    }
    @Override public void onBackPressed() { super.onBackPressed(); }
    @Override protected void onResume() { super.onResume(); AppChrome.selectCurrentTab(this, R.id.nav_server); }
    @Override public void onStart() { super.onStart(); visible = true; failedThumbnailKeys.clear(); refresh(); handler.postDelayed(poll, 20_000L); }
    @Override public void onStop() { visible = false; handler.removeCallbacks(poll); super.onStop(); }
    @Override public void onDestroy() { executor.shutdownNow(); super.onDestroy(); }

    private View buildView() {
        android.widget.ScrollView root = new android.widget.ScrollView(this);
        root.setFillViewport(true); root.setBackgroundResource(R.drawable.lm_screen_background);
        LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(16), dp(20), dp(96)); root.addView(page);
        android.widget.FrameLayout heading = new android.widget.FrameLayout(this);
        heading.setMinimumHeight(dp(88));
        LinearLayout titleGroup = new LinearLayout(this); titleGroup.setOrientation(LinearLayout.VERTICAL); titleGroup.setGravity(Gravity.CENTER);
        android.widget.FrameLayout.LayoutParams centered = new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        TextView title = text("Live Monitor 2.0", 30); title.setTypeface(android.graphics.Typeface.SERIF); title.setGravity(Gravity.CENTER); title.setSingleLine(true); titleGroup.addView(title);
        subtitleView = text("Server · 0 channels", 15); subtitleView.setTextColor(0xff9ADAA0); subtitleView.setGravity(Gravity.CENTER); titleGroup.addView(subtitleView);
        heading.addView(titleGroup, centered);
        ImageButton settings = AppChrome.settingsButton(this);
        android.widget.FrameLayout.LayoutParams settingsParams = new android.widget.FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END | Gravity.CENTER_VERTICAL); heading.addView(settings, settingsParams); page.addView(heading);

        LinearLayout addRow = new LinearLayout(this); addRow.setGravity(Gravity.CENTER_VERTICAL); addRow.setBackgroundResource(R.drawable.lm_search_container_background);
        addRow.setPadding(dp(18), dp(5), dp(6), dp(5)); LinearLayout.LayoutParams addParams = new LinearLayout.LayoutParams(-1, dp(58)); addParams.topMargin = dp(4); page.addView(addRow, addParams);
        urlInput = new EditText(this); urlInput.setSingleLine(true); urlInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI); urlInput.setHint("Paste YouTube channel URL..."); urlInput.setTextColor(getResources().getColor(R.color.lm_text_primary)); urlInput.setHintTextColor(0xff91A0AA); urlInput.setTextSize(18); urlInput.setBackgroundColor(android.graphics.Color.TRANSPARENT); urlInput.setPadding(0, 0, dp(8), 0);
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(0, -1, 1); inputParams.rightMargin = dp(10);
        addRow.addView(urlInput, inputParams);
        MaterialButton add = new MaterialButton(this); add.setText("＋  ADD"); add.setTextColor(getResources().getColor(R.color.text)); add.setTextSize(18); add.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)); add.setLetterSpacing(0.05f); add.setBackgroundResource(R.drawable.lm_blue_add_pill_background); add.setStateListAnimator(null); add.setMinWidth(0); add.setMinimumWidth(0); add.setPadding(dp(14), 0, dp(14), 0); addRow.addView(add, new LinearLayout.LayoutParams(dp(130), -1)); add.setOnClickListener(v -> submitChannel());
        ImageButton refresh = iconButton(R.drawable.ic_refresh_24, "Refresh server"); LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(dp(40), dp(44)); refreshParams.leftMargin = dp(3); addRow.addView(refresh, refreshParams); refresh.setOnClickListener(v -> refresh());

        LinearLayout sectionToggle = new LinearLayout(this); sectionToggle.setOrientation(LinearLayout.HORIZONTAL);
        monitoringSectionButton = new Button(this); monitoringSectionButton.setText("Monitoring"); monitoringSectionButton.setAllCaps(false);
        recordedFilesSectionButton = new Button(this); recordedFilesSectionButton.setText("Recorded Files"); recordedFilesSectionButton.setAllCaps(false);
        sectionToggle.addView(monitoringSectionButton, new LinearLayout.LayoutParams(0, dp(40), 1f));
        LinearLayout.LayoutParams recordedParams = new LinearLayout.LayoutParams(0, dp(40), 1f); recordedParams.leftMargin = dp(6);
        sectionToggle.addView(recordedFilesSectionButton, recordedParams);
        LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toggleParams.topMargin = dp(8); toggleParams.bottomMargin = dp(8); page.addView(sectionToggle, toggleParams);
        monitoringSectionButton.setOnClickListener(v -> selectSection(SECTION_MONITORING));
        recordedFilesSectionButton.setOnClickListener(v -> selectSection(SECTION_RECORDED_FILES));

        statusView = text("Checking server…", 14); statusView.setPadding(0, dp(10), 0, dp(2)); page.addView(statusView);
        LinearLayout diskRow = new LinearLayout(this);
        diskRow.setOrientation(LinearLayout.VERTICAL);
        diskRow.setGravity(Gravity.CENTER_HORIZONTAL);
        diskRow.setPadding(dp(10), dp(10), dp(10), dp(10));
        diskRow.setBackgroundResource(R.drawable.lm_glass_card_background);
        TextView diskTitle = text("Server storage health", 16);
        diskTitle.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        diskTitle.setGravity(Gravity.CENTER);
        diskRow.addView(diskTitle, new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout gaugeFrame = new FrameLayout(this);
        LinearLayout.LayoutParams gaugeParams = new LinearLayout.LayoutParams(dp(128), dp(128));
        gaugeParams.topMargin = dp(4);
        diskGauge = new StorageGaugeView(this);
        gaugeFrame.addView(diskGauge, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout gaugeLabels = new LinearLayout(this);
        gaugeLabels.setOrientation(LinearLayout.VERTICAL);
        gaugeLabels.setGravity(Gravity.CENTER);
        diskView = text("Checking", 23);
        diskView.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        gaugeLabels.addView(diskView);
        diskPercentView = text("Free space", 12);
        diskPercentView.setTextColor(getResources().getColor(R.color.lm_text_secondary));
        gaugeLabels.addView(diskPercentView);
        gaugeFrame.addView(gaugeLabels, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        diskRow.addView(gaugeFrame, gaugeParams);
        LinearLayout percentLabels = new LinearLayout(this);
        percentLabels.setOrientation(LinearLayout.HORIZONTAL);
        percentLabels.setPadding(dp(8), 0, dp(8), 0);
        TextView zeroLabel = text("0%", 12);
        zeroLabel.setTextColor(getResources().getColor(R.color.lm_text_secondary));
        TextView fullLabel = text("100%", 12);
        fullLabel.setTextColor(getResources().getColor(R.color.lm_text_secondary));
        fullLabel.setGravity(Gravity.END);
        percentLabels.addView(zeroLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        percentLabels.addView(fullLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        diskRow.addView(percentLabels, new LinearLayout.LayoutParams(dp(128), -2));
        TextView folderLabel = text("Recordings folder", 12);
        folderLabel.setTextColor(getResources().getColor(R.color.lm_text_secondary));
        folderLabel.setGravity(Gravity.CENTER);
        diskRow.addView(folderLabel);
        LinearLayout.LayoutParams diskCardParams = new LinearLayout.LayoutParams(-1, -2);
        diskCardParams.bottomMargin = dp(8);
        diskRow.setVisibility(View.GONE);
        page.addView(diskRow, diskCardParams);
        errorView = text("", 14); errorView.setTextColor(0xfff28b82); errorView.setPadding(0, dp(6), 0, dp(2)); page.addView(errorView);
        channelContainer = new LinearLayout(this); channelContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cardsParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        page.addView(channelContainer, cardsParams);
        emptyView = text("No server recordings found.", 15); emptyView.setGravity(Gravity.CENTER); page.addView(emptyView);
        recordingContainer = new LinearLayout(this); recordingContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams recordingCardsParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        page.addView(recordingContainer, recordingCardsParams);
        selectSection(selectedSection);
        return root;
    }

    private void selectSection(int section) {
        selectedSection = section == SECTION_RECORDED_FILES ? SECTION_RECORDED_FILES : SECTION_MONITORING;
        getPreferences(MODE_PRIVATE).edit().putInt("selected_server_section", selectedSection).apply();
        styleSectionButton(monitoringSectionButton, selectedSection == SECTION_MONITORING);
        styleSectionButton(recordedFilesSectionButton, selectedSection == SECTION_RECORDED_FILES);
        if (channelContainer != null) channelContainer.setVisibility(selectedSection == SECTION_MONITORING ? View.VISIBLE : View.GONE);
        if (recordingContainer != null) recordingContainer.setVisibility(selectedSection == SECTION_RECORDED_FILES ? View.VISIBLE : View.GONE);
        if (emptyView != null) emptyView.setVisibility(selectedSection == SECTION_RECORDED_FILES && recordings.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void styleSectionButton(Button button, boolean selected) {
        if (button == null) return;
        button.setTextColor(selected ? getResources().getColor(R.color.white) : getResources().getColor(R.color.text_secondary));
        if (selected) {
            button.setBackgroundResource(R.drawable.lm_button_primary_background);
            button.setBackgroundTintList(null);
        } else {
            button.setBackgroundResource(R.drawable.lm_glass_button_background);
            button.setBackgroundTintList(null);
        }
    }

    private ImageButton iconButton(int icon, String description) { ImageButton button = new ImageButton(this); button.setImageResource(icon); button.setContentDescription(description); button.setPadding(dp(10), dp(10), dp(10), dp(10)); button.setBackgroundResource(android.R.drawable.list_selector_background); if (android.os.Build.VERSION.SDK_INT >= 21) button.setImageTintList(android.content.res.ColorStateList.valueOf(0xffAEB7C2)); return button; }

    private void refresh() {
        if (!OracleServerSettings.isConfigured(this)) { showError("Set the Server URL and API token in Settings → Oracle Server."); return; }
        executor.execute(() -> {
            try {
                OracleControlClient api = new OracleControlClient(this);
                JSONObject status = api.get("/status"); JSONObject files = api.get("/recordings");
                List<ServerRecordingGrouper.RemoteFile> loaded = new ArrayList<>(); JSONArray array = files.optJSONArray("recordings");
                if (array != null) for (int i = 0; i < array.length(); i++) {
                    JSONObject file = array.optJSONObject(i);
                    if (file != null) {
                        JSONObject upload = file.optJSONObject("upload");
                        loaded.add(new ServerRecordingGrouper.RemoteFile(
                        file.optString("name"), file.optLong("size"), file.optLong("modified"), file.optBoolean("in_progress"),
                        file.isNull("duration") ? -1 : file.optLong("duration", -1),
                        upload == null ? null : upload.optString("status", "none"),
                        upload == null ? "" : retryAt(upload.opt("retry_at")),
                        upload == null ? null : optionalString(upload, "yt_status"),
                        upload == null ? null : optionalString(upload, "yt_privacy"),
                        upload == null ? null : optionalString(upload, "yt_reason"),
                        upload == null ? null : optionalString(upload, "yt_checked_at")));
                    }
                }
                runOnUiThread(() -> showData(status, loaded));
            } catch (Exception error) { runOnUiThread(() -> showError(readableError(error))); }
        });
    }

    private void showData(JSONObject status, List<ServerRecordingGrouper.RemoteFile> loaded) {
        errorView.setText(""); JSONArray list = status.optJSONArray("channels");
        List<RemoteChannel> channels = new ArrayList<>();
        double serverTime = status.optDouble("server_time", 0d);
        if (list != null) for (int i = 0; i < list.length(); i++) { JSONObject channel = list.optJSONObject(i); if (channel == null) continue;
            channels.add(RemoteChannel.from(channel, serverTime));
        }
        statusView.setText(""); statusView.setVisibility(View.GONE); subtitleView.setText("Server · " + channels.size() + " " + (channels.size() == 1 ? "channel" : "channels"));
        JSONObject disk = status.optJSONObject("disk"); View diskRow = (View) diskGauge.getParent().getParent();
        if (disk != null && disk.optLong("total") > 0) {
            long total = disk.optLong("total"), free = disk.optLong("free");
            double freePercent = Math.max(0d, Math.min(100d, (free * 100d) / total));
            diskView.setText(gb(free) + " GB");
            diskPercentView.setText(String.format(Locale.US, "%.1f%% free", freePercent));
            diskGauge.setFreePercent((float) freePercent);
            diskRow.setVisibility(View.VISIBLE);
        } else diskRow.setVisibility(View.GONE);
        recordings.clear(); recordings.addAll(ServerRecordingGrouper.group(loaded));
        renderChannels(channels);
        renderRecordings();
        selectSection(selectedSection);
    }
    private void showError(String message) { errorView.setText(message); statusView.setText("Server status unavailable."); statusView.setVisibility(View.VISIBLE); diskView.setText(""); if (diskGauge != null && diskGauge.getParent() != null && diskGauge.getParent().getParent() != null) ((View) diskGauge.getParent().getParent()).setVisibility(View.GONE); if (channelContainer != null) channelContainer.removeAllViews(); recordings.clear(); renderRecordings(); }

    private void renderChannels(List<RemoteChannel> channels) {
        channelContainer.removeAllViews();
        if (channels.isEmpty()) { channelContainer.addView(text("No configured server channels.", 14)); return; }
        List<RemoteChannel> ordered = new ArrayList<>(channels);
        java.util.Collections.sort(ordered, (left, right) -> {
            boolean leftActive = isStatus(left, "recording") || isStatus(left, "finalizing");
            boolean rightActive = isStatus(right, "recording") || isStatus(right, "finalizing");
            if (leftActive != rightActive) return leftActive ? -1 : 1;
            if (leftActive) return Double.compare(right.recordingStartedAt, left.recordingStartedAt);
            return 0;
        });
        for (RemoteChannel channel : ordered) {
            boolean recording = isStatus(channel, "recording");
            boolean finalizing = isStatus(channel, "finalizing");
            boolean active = recording || finalizing;
            boolean paused = isStatus(channel, "paused");
            boolean stopped = isStatus(channel, "stopped");
            boolean failed = isStatus(channel, "failed");
            ChannelCardView.Model model = new ChannelCardView.Model();
            model.title = channel.name == null || channel.name.trim().isEmpty() ? "@channel"
                : channel.name.startsWith("@") ? channel.name : "@" + channel.name;
            model.badgeLabel = finalizing ? "Finalizing" : active ? "Recording" : stopped ? "Stopped"
                : failed ? "Failed" : paused ? "Paused" : "Monitoring";
            model.badgeStyle = finalizing ? ChannelCardView.BADGE_FINALIZING
                : active ? ChannelCardView.BADGE_RECORDING : stopped || failed ? ChannelCardView.BADGE_STOPPED
                : paused ? ChannelCardView.BADGE_PAUSED : ChannelCardView.BADGE_MONITORING;
            model.subLineError = channel.lastError != null && !channel.lastError.trim().isEmpty();
            model.subLine = model.subLineError ? "Error: " + channel.lastError.trim()
                : active ? ChannelAdapter.recordingSubLine(channel.title, channel.videoId)
                : paused ? "Monitoring paused" : "Waiting for stream";
            if (active) {
                model.statLabel1 = "Elapsed"; model.statLabel2 = "Quality"; model.statLabel3 = "Size";
                model.stat1 = formatServerElapsed(channel);
                model.stat2 = channel.quality == null || channel.quality.isEmpty() ? "—" : channel.quality;
                ServerRecordingGrouper.Group group = findRecordingGroup(channel, channels);
                model.stat3 = group == null ? "—" : bytes(group.totalSize);
            } else {
                model.statLabel1 = "Checked"; model.statLabel2 = "Quality"; model.statLabel3 = "Last live";
                model.stat1 = formatServerAge(channel.serverTime, channel.lastCheckAt);
                model.stat2 = channel.quality == null || channel.quality.trim().isEmpty() ? "—" : channel.quality.trim();
                model.stat3 = channel.lastLiveAt > 0d
                    ? formatServerAge(channel.serverTime, channel.lastLiveAt)
                    : channel.hasLastCheckAt ? "None yet" : "—";
            }
            boolean pausedAction = "paused".equals(channel.status);
            boolean canStart = pausedAction || "idle".equals(channel.status);
            model.button1 = pausedAction ? "Resume" : "Start";
            model.button1Enabled = canStart;
            model.button2 = "Stop";
            model.button2Enabled = !paused;
            model.button3 = "Delete";
            model.button3Enabled = !active;
            model.button1Click = v -> channelAction(channel, pausedAction ? "resume" : "start");
            model.button2Click = v -> channelAction(channel, "stop");
            model.button3Click = v -> confirmDeleteChannel(channel);
            channelContainer.addView(new ChannelCardView(this, model));
        }
    }

    private boolean isStatus(RemoteChannel channel, String status) {
        return channel != null && status.equalsIgnoreCase(channel.status);
    }

    private String formatServerElapsed(RemoteChannel channel) {
        if (channel.serverTime <= 0d || channel.recordingStartedAt <= 0d) return "—";
        long seconds = Math.max(0L, (long) (channel.serverTime - channel.recordingStartedAt));
        return RecordingProgressTracker.formatDuration(seconds);
    }

    private String formatServerAge(double serverTime, double timestamp) {
        if (serverTime <= 0d || timestamp <= 0d) return "—";
        long seconds = Math.max(0L, (long) (serverTime - timestamp));
        if (seconds < 60L) return "just now";
        if (seconds < 3600L) return (seconds / 60L) + "m";
        if (seconds < 86400L) return (seconds / 3600L) + "h";
        return (seconds / 86400L) + "d";
    }

    private boolean isJustNow(double serverTime, double timestamp) {
        return serverTime > 0d && timestamp > 0d && Math.max(0L, (long) (serverTime - timestamp)) < 60L;
    }

    private ServerRecordingGrouper.Group findRecordingGroup(RemoteChannel target, List<RemoteChannel> channels) {
        List<ServerRecordingGrouper.Group> inProgress = new ArrayList<>();
        ServerRecordingGrouper.Group matching = null;
        String title = normalizeGroupTitle(target.title == null || target.title.trim().isEmpty()
            ? target.name : target.title);
        for (ServerRecordingGrouper.Group group : recordings) {
            if (!group.isInProgress()) continue;
            inProgress.add(group);
            String baseName = normalizeGroupTitle(group.baseName);
            if (!title.isEmpty() && baseName.startsWith(title)
                && (matching == null || group.modified > matching.modified)) {
                matching = group;
            }
        }
        if (matching != null) return matching;

        int recordingChannels = 0;
        for (RemoteChannel channel : channels) {
            if (isStatus(channel, "recording") || isStatus(channel, "finalizing")) recordingChannels++;
        }
        return inProgress.size() == 1 && recordingChannels == 1 ? inProgress.get(0) : null;
    }

    private static String normalizeGroupTitle(String value) {
        if (value == null) return "";
        String lower = value.toLowerCase(Locale.US);
        StringBuilder normalized = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char character = lower.charAt(i);
            if (Character.isLetterOrDigit(character)) normalized.append(character);
        }
        return normalized.toString();
    }

    private Button actionButton(String label) {
        Button button = new Button(this); button.setText(label); AppCardStyle.styleHomeActionButton(this, button);
        if ("Delete".equals(label)) {
            button.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_delete_24, 0, 0, 0);
            button.setCompoundDrawablePadding(dp(4));
        }
        button.setMinHeight(dp(40)); button.setMinimumHeight(dp(40)); return button;
    }

    private void addWeightedAction(LinearLayout row, Button button, boolean addGap) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(40), 1f);
        if (addGap) params.leftMargin = dp(8);
        row.addView(button, params);
    }

    private LinearLayout newServerCard(LinearLayout parent) {
        FrameLayout outer = new FrameLayout(this);
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        AppCardStyle.applyHomeCard(this, outer, card);
        outer.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        parent.addView(outer, params);
        return card;
    }

    private String durationLabel(long seconds) {
        if (seconds < 0L) return "";
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long remainder = seconds % 60L;
        return hours > 0L ? String.format(Locale.US, "%d:%02d:%02d", hours, minutes, remainder)
            : String.format(Locale.US, "%d:%02d", seconds / 60L, remainder);
    }

    private void addRecordingInfo(LinearLayout card, ServerRecordingGrouper.Group group) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout thumbnailFrame = new FrameLayout(this);
        ImageView thumbnail = new ImageView(this);
        thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbnail.setBackgroundColor(getResources().getColor(R.color.lm_bg_deep));
        thumbnailFrame.addView(thumbnail, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView lengthBadge = new TextView(this);
        lengthBadge.setTextColor(0xFFFFFFFF);
        lengthBadge.setTextSize(12);
        lengthBadge.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        lengthBadge.setGravity(Gravity.CENTER);
        lengthBadge.setPadding(dp(6), dp(2), dp(6), dp(2));
        android.graphics.drawable.GradientDrawable badgeBackground = new android.graphics.drawable.GradientDrawable();
        badgeBackground.setColor(android.graphics.Color.argb(190, 0, 0, 0));
        badgeBackground.setCornerRadius(dp(3));
        lengthBadge.setBackground(badgeBackground);
        FrameLayout.LayoutParams badgeParams = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.BOTTOM);
        badgeParams.setMargins(0, 0, dp(6), dp(5));
        thumbnailFrame.addView(lengthBadge, badgeParams);
        LinearLayout.LayoutParams imageParams = new LinearLayout.LayoutParams(dp(120), dp(68));
        imageParams.rightMargin = dp(12);
        row.addView(thumbnailFrame, imageParams);
        long badgeSeconds = -1L;
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        row.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (group.isPartial()) {
            info.addView(text("Partial recording", 16));
            TextView details = text(group.baseName + " · " + group.mediaFiles.size() + " parts · " + bytes(group.totalSize) + " · " + relative(group.modified), 13);
            details.setTextColor(getResources().getColor(R.color.lm_text_secondary));
            info.addView(details);
            List<ServerRecordingGrouper.RemoteFile> ordered = new ArrayList<>(group.mediaFiles);
            java.util.Collections.sort(ordered, (left, right) -> Long.compare(left.modified, right.modified));
            StringBuilder parts = new StringBuilder("Part lengths: ");
            for (int i = 0; i < ordered.size(); i++) {
                badgeSeconds = Math.max(badgeSeconds, ordered.get(i).durationSeconds);
                if (i > 0) parts.append(" + ");
                String length = durationLabel(ordered.get(i).durationSeconds);
                parts.append(length.isEmpty() ? "?" : length);
            }
            TextView lengths = text(parts.toString(), 11);
            lengths.setTextColor(getResources().getColor(R.color.lm_text_secondary));
            info.addView(lengths);
        } else {
            ServerRecordingGrouper.RemoteFile file = group.mediaFiles.get(0);
            info.addView(text(file.name, 16));
            badgeSeconds = file.durationSeconds;
            String detailsText = bytes(group.totalSize) + " · " + relative(group.modified);
            TextView details = text(detailsText, 13);
            details.setTextColor(getResources().getColor(R.color.lm_text_secondary));
            info.addView(details);
        }
        String badgeText = durationLabel(badgeSeconds);
        lengthBadge.setText(badgeText);
        lengthBadge.setVisibility(badgeText.isEmpty() ? View.GONE : View.VISIBLE);
        card.addView(row);
        loadThumbnail(thumbnail, group);
    }

    private void loadThumbnail(ImageView image, ServerRecordingGrouper.Group group) {
        if (group.mediaFiles.isEmpty()) return;
        ServerRecordingGrouper.RemoteFile oldest = group.mediaFiles.get(0);
        for (ServerRecordingGrouper.RemoteFile file : group.mediaFiles) if (file.modified < oldest.modified) oldest = file;
        final ServerRecordingGrouper.RemoteFile media = oldest;
        final String key = media.name + "|" + media.size + "|" + media.modified;
        final Object cardTag = new Object();
        image.setTag(cardTag);
        Bitmap cached = thumbnailCache.get(key);
        if (cached != null) { image.setImageBitmap(cached); return; }
        Long lastFailure = failedThumbnailKeys.get(key);
        if ((lastFailure != null && System.currentTimeMillis() - lastFailure < 60_000L)
            || !loadingThumbnailKeys.add(key)) return;
        executor.execute(() -> {
            try {
                byte[] bytes = new OracleControlClient(this).getBytes("/thumbnails/" + Uri.encode(media.name), 1_000_000);
                BitmapFactory.Options bounds = new BitmapFactory.Options(); bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IOException("Invalid thumbnail image.");
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inSampleSize = 1;
                while (bounds.outWidth / (options.inSampleSize * 2) >= dp(120)
                    && bounds.outHeight / (options.inSampleSize * 2) >= dp(68)) options.inSampleSize *= 2;
                Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                if (bitmap == null) throw new IOException("Invalid thumbnail image.");
                thumbnailCache.put(key, bitmap);
                failedThumbnailKeys.remove(key);
                runOnUiThread(() -> { if (image.getTag() == cardTag && image.getParent() != null) image.setImageBitmap(bitmap); });
            } catch (Exception | OutOfMemoryError ignored) {
                failedThumbnailKeys.put(key, System.currentTimeMillis());
            } finally {
                loadingThumbnailKeys.remove(key);
            }
        });
    }

    private void submitChannel() {
        String url = urlInput.getText().toString().trim(); if (url.isEmpty()) { urlInput.setError("Paste a YouTube channel URL"); return; }
        List<String> segments = Uri.parse(url).getPathSegments();
        String path = segments.isEmpty() ? "channel" : segments.get(segments.size() - 1);
        if ("live".equalsIgnoreCase(path) && segments.size() > 1) path = segments.get(segments.size() - 2);
        while (path.startsWith("@")) path = path.substring(1);
        String name = path.replaceFirst("(?i)\\.(html?|php)$", "").replaceAll("[^A-Za-z0-9_-]", "_").replaceAll("^_+|_+$", "");
        if (name.length() > 64) name = name.substring(0, 64);
        name = name.replaceAll("^_+|_+$", "");
        if (name.isEmpty()) name = "channel";
        JSONObject body = new JSONObject(); try { body.put("name", name); body.put("url", url); body.put("quality", "480p"); } catch (Exception ignored) { return; }
        executor.execute(() -> { try { new OracleControlClient(this).post("/channels", body); runOnUiThread(() -> { urlInput.setText(""); Toast.makeText(this, "Channel added.", Toast.LENGTH_SHORT).show(); refresh(); }); } catch (Exception error) { runOnUiThread(() -> Toast.makeText(this, actionError(error), Toast.LENGTH_LONG).show()); } });
    }
    private void renderRecordings() {
        if (recordingContainer == null) return;
        recordingContainer.removeAllViews(); emptyView.setVisibility(selectedSection == SECTION_RECORDED_FILES && recordings.isEmpty() ? View.VISIBLE : View.GONE);
        for (ServerRecordingGrouper.Group group : recordings) {
            LinearLayout card = newServerCard(recordingContainer);
            UploadChip uploadChip = uploadChip(group);
            if (uploadChip != null) {
                TextView chip = text(uploadChip.label, 12); chip.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                int chipTextColor = 0xffB9F6CA;
                int chipFillColor = 0x3325C46A;
                if (uploadChip.kind == UploadChip.WARNING) {
                    chipTextColor = 0xffffd180; chipFillColor = 0x33FFAB40;
                } else if (uploadChip.kind == UploadChip.NEUTRAL) {
                    chipTextColor = 0xffCFD8DC; chipFillColor = 0x33263238;
                } else if (uploadChip.kind == UploadChip.ERROR || uploadChip.kind == UploadChip.FAILED) {
                    chipTextColor = 0xffff8a9e; chipFillColor = 0x33F44366;
                } else if ("Uploading".equals(uploadChip.label) || "Processing".equals(uploadChip.label)) {
                    chipTextColor = 0xff80DEEA; chipFillColor = 0x3333BCD0;
                } else if (uploadChip.label.startsWith("Waiting")) {
                    chipTextColor = 0xffFFD180; chipFillColor = 0x33FFAB40;
                } else if ("Failed".equals(uploadChip.label) || "Recording".equals(uploadChip.label)) {
                    chipTextColor = 0xffff8a9e; chipFillColor = 0x33F44366;
                }
                if (!uploadChip.accessibility.isEmpty()) chip.setContentDescription(uploadChip.label + ". " + uploadChip.accessibility);
                chip.setTextColor(chipTextColor); chip.setPadding(dp(9), dp(4), dp(9), dp(4));
                android.graphics.drawable.GradientDrawable chipBg = new android.graphics.drawable.GradientDrawable();
                chipBg.setColor(chipFillColor); chipBg.setCornerRadius(dp(14)); chip.setBackground(chipBg);
                LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(-2, -2); chipParams.bottomMargin = dp(7); card.addView(chip, chipParams);
            }
            if (group.isPartial()) {
                addRecordingInfo(card, group);
            } else if (group.isInProgress()) {
                TextView name = text(group.baseName, 16); name.setTextColor(getResources().getColor(R.color.info)); card.addView(name);
                TextView details = text("Recording... · " + bytes(group.totalSize), 13);
                details.setTextColor(getResources().getColor(R.color.lm_text_secondary)); card.addView(details);
            } else {
                addRecordingInfo(card, group);
            }

            if (!group.isInProgress()) {
                LinearLayout actions = new LinearLayout(this); actions.setGravity(Gravity.END);
                Button down = actionButton("Download"); down.setOnClickListener(v -> downloadGroup(group));
                Button del = actionButton("Delete"); del.setOnClickListener(v -> confirmDelete(group));
                addWeightedAction(actions, down, false); addWeightedAction(actions, del, true); card.addView(actions);
            }
        }
    }

    private static final class UploadChip {
        static final int NORMAL = 0, WARNING = 1, ERROR = 2, FAILED = 3, NEUTRAL = 4;
        final String label;
        final int kind;
        final String accessibility;
        UploadChip(String label, int kind, String accessibility) {
            this.label = label; this.kind = kind; this.accessibility = accessibility;
        }
    }

    private UploadChip uploadChip(ServerRecordingGrouper.Group group) {
        if (group.files.isEmpty()) return null;
        if (group.isInProgress()) return new UploadChip("Recording", UploadChip.FAILED, "");
        ServerRecordingGrouper.RemoteFile file = null;
        for (ServerRecordingGrouper.RemoteFile candidate : group.files) {
            if (candidate.uploadStatus != null && !"none".equalsIgnoreCase(candidate.uploadStatus)) {
                file = candidate; break;
            }
        }
        if (file == null) return null;
        if ("uploaded".equalsIgnoreCase(file.uploadStatus) && file.ytStatus != null && !file.ytStatus.trim().isEmpty()) {
            String detail = youtubeCheckDetail(file);
            switch (file.ytStatus.toLowerCase(Locale.US)) {
                case "processed":
                    if ("private".equalsIgnoreCase(file.ytPrivacy))
                        return new UploadChip(getString(R.string.upload_chip_private), UploadChip.NORMAL, detail);
                    return new UploadChip(getString(R.string.upload_chip_not_private), UploadChip.WARNING, detail);
                case "uploaded": return new UploadChip(getString(R.string.upload_chip_processing), UploadChip.NEUTRAL, detail);
                case "rejected": return new UploadChip(getString(R.string.upload_chip_rejected), UploadChip.ERROR, detail);
                case "failed": return new UploadChip(getString(R.string.upload_chip_failed), UploadChip.FAILED, detail);
                case "missing": case "deleted":
                    return new UploadChip(getString(R.string.upload_chip_removed), UploadChip.ERROR, detail);
                default: break;
            }
        }
        switch (file.uploadStatus.toLowerCase(Locale.US)) {
            case "uploading": return new UploadChip("Uploading", UploadChip.NORMAL, "");
            case "waiting": case "retry": case "rate_limited": case "limit_reached":
                return new UploadChip(file.retryAt.isEmpty() ? "Waiting" : "Waiting · next try " + file.retryAt, UploadChip.NORMAL, "");
            case "uploaded": return new UploadChip("Uploaded", UploadChip.NORMAL, "");
            case "failed": return new UploadChip("Failed", UploadChip.FAILED, "");
            default: return null;
        }
    }

    private String youtubeCheckDetail(ServerRecordingGrouper.RemoteFile file) {
        List<String> parts = new ArrayList<>();
        if (file.ytReason != null && !file.ytReason.trim().isEmpty()) parts.add(file.ytReason.trim());
        Long checkedAt = parseTimestamp(file.ytCheckedAt);
        if (checkedAt != null) {
            CharSequence relative = android.text.format.DateUtils.getRelativeTimeSpanString(
                checkedAt, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS);
            parts.add(getString(R.string.youtube_checked, relative));
        }
        return android.text.TextUtils.join(". ", parts);
    }

    private static Long parseTimestamp(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        try { return java.time.Instant.parse(value.trim()).toEpochMilli(); }
        catch (Exception ignored) { return null; }
    }

    private static String optionalString(JSONObject object, String key) {
        return object.has(key) && !object.isNull(key) ? object.optString(key, null) : null;
    }

    private static String retryAt(Object value) {
        if (!(value instanceof Number)) return "";
        java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("MMM d, h:mm a", Locale.getDefault());
        return format.format(new java.util.Date(((Number) value).longValue() * 1000L));
    }

    private void downloadGroup(ServerRecordingGrouper.Group group) {
        if (group == null || group.isInProgress()) return;
        for (ServerRecordingGrouper.RemoteFile file : group.mediaFiles) {
            if (file.size > 0L) download(file);
        }
    }

    private void channelAction(RemoteChannel channel, String action) { executor.execute(() -> { try { new OracleControlClient(this).post("/channels/" + Uri.encode(channel.name) + "/" + action, new JSONObject()); runOnUiThread(() -> { Toast.makeText(this, "Channel " + action + " requested.", Toast.LENGTH_SHORT).show(); refresh(); }); } catch (Exception error) { runOnUiThread(() -> Toast.makeText(this, actionError(error), Toast.LENGTH_LONG).show()); } }); }
    private void confirmDeleteChannel(RemoteChannel channel) { new AlertDialog.Builder(this).setTitle("Remove channel?").setMessage("Remove " + channel.name + " from server monitoring? Existing recordings are kept.").setNegativeButton("Cancel", null).setPositiveButton("Remove", (d, w) -> deleteChannel(channel)).show(); }
    private void deleteChannel(RemoteChannel channel) { executor.execute(() -> { try { new OracleControlClient(this).delete("/channels/" + Uri.encode(channel.name)); runOnUiThread(() -> { Toast.makeText(this, "Channel removed.", Toast.LENGTH_SHORT).show(); refresh(); }); } catch (Exception error) { runOnUiThread(() -> Toast.makeText(this, actionError(error), Toast.LENGTH_LONG).show()); } }); }
    private void confirmDelete(ServerRecordingGrouper.Group group) {
        if (group == null) return;
        String description = group.isPartial() ? group.baseName + " and its " + group.mediaFiles.size() + " part(s)" : group.baseName;
        new AlertDialog.Builder(this).setTitle("Delete recording?").setMessage("Delete " + description + " from the server? This cannot be undone.")
            .setNegativeButton("Cancel", null).setPositiveButton("Delete", (d, w) -> delete(group)).show();
    }
    private void delete(ServerRecordingGrouper.Group group) { executor.execute(() -> {
        Exception failure = null;
        OracleControlClient api = new OracleControlClient(this);
        for (ServerRecordingGrouper.RemoteFile file : group.files) {
            try { api.delete("/recordings/" + Uri.encode(file.name)); }
            catch (Exception error) {
                if (!(error instanceof OracleControlClient.ApiException) || ((OracleControlClient.ApiException) error).getStatusCode() != 404) {
                    if (failure == null) failure = error;
                }
            }
        }
        Exception result = failure;
        runOnUiThread(() -> {
            if (result == null) { Toast.makeText(this, "Deleted.", Toast.LENGTH_SHORT).show(); refresh(); }
            else Toast.makeText(this, deleteError(result), Toast.LENGTH_LONG).show();
        });
    }); }
    private void download(ServerRecordingGrouper.RemoteFile recording) {
        try {
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(OracleServerSettings.getBaseUrl(this) + "/recordings/" + Uri.encode(recording.name)));
            request.addRequestHeader("Authorization", "Bearer " + OracleServerSettings.getDeviceToken(this)); request.setTitle(recording.name);
            request.setDescription("Downloading server recording"); request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            File destination = new File(new RecordingFileManager(this).getCompletedDirectory(), recording.name);
            request.setDestinationUri(Uri.fromFile(destination));
            long id = ((DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(request);
            android.util.Log.i("ServerDownload", "Started id=" + id + " private=" + destination.getAbsolutePath());
            Toast.makeText(this, "Download started.", Toast.LENGTH_SHORT).show();
        } catch (Exception error) { Toast.makeText(this, "Unable to start download: " + error.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    private String readableError(Exception error) { return error instanceof OracleControlClient.ApiException && ((OracleControlClient.ApiException) error).getStatusCode() == 401 ? "Unauthorized — check the Server API token." : "Cannot reach server. Check Tailscale, the server address, and server status."; }
    private String deleteError(Exception error) { if (error instanceof OracleControlClient.ApiException) { int code = ((OracleControlClient.ApiException) error).getStatusCode(); if (code == 409) return "Still recording — try again after it finishes"; if (code == 404) return "Already deleted"; } return readableError(error); }
    private String actionError(Exception error) { if (error instanceof OracleControlClient.ApiException) { int code = ((OracleControlClient.ApiException) error).getStatusCode(); if (code == 409) return "Action is unavailable while this channel is recording."; if (code == 400) return "Check the channel name, YouTube URL, and quality."; if (code == 404) return "Channel no longer exists."; } return readableError(error); }
    private TextView text(String value, int size) { TextView text = new TextView(this); text.setText(value); text.setTextSize(size); text.setTextColor(getResources().getColor(R.color.lm_text_primary)); return text; }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private static String bytes(long value) { if (value < 1024) return value + " B"; String[] u = {"KB", "MB", "GB", "TB"}; double n = value; int i = -1; do { n /= 1024; i++; } while (n >= 1024 && i < u.length - 1); return String.format(Locale.US, "%.1f %s", n, u[i]); }
    private static String gb(long value) { return String.format(Locale.US, "%.1f", value / 1073741824.0d); }
    private static String relative(long seconds) { long delta = Math.max(0, System.currentTimeMillis() / 1000 - seconds); if (delta < 60) return "just now"; if (delta < 3600) return delta / 60 + " minutes ago"; if (delta < 86400) return delta / 3600 + " hours ago"; return delta / 86400 + " days ago"; }
    private static final class RemoteChannel {
        String name, url, quality, status, title, lastError, videoId;
        double serverTime, recordingStartedAt, lastCheckAt, lastLiveAt;
        boolean hasLastCheckAt;

        String displayTitle() {
            if (title != null && !title.trim().isEmpty()) return title.trim();
            if (name == null || name.trim().isEmpty()) return "Unknown channel";
            return name.startsWith("@") ? name : "@" + name;
        }

        static RemoteChannel from(JSONObject json, double serverTime) {
            RemoteChannel channel = new RemoteChannel();
            channel.name = json.optString("name");
            channel.url = json.optString("url");
            channel.quality = json.optString("quality", "480p");
            channel.status = json.optString("status", "unknown");
            channel.title = json.optString("title");
            channel.lastError = json.optString("last_error");
            channel.videoId = json.optString("video_id");
            channel.serverTime = serverTime;
            channel.recordingStartedAt = json.optDouble("recording_started_at", 0d);
            channel.hasLastCheckAt = json.has("last_check_at");
            channel.lastCheckAt = json.optDouble("last_check_at", 0d);
            channel.lastLiveAt = json.optDouble("last_live_at", 0d);
            return channel;
        }
    }
}
