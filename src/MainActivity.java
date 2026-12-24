package io.github.tommilin.bookconverter;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.view.MotionEvent;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.Locale;
import java.net.*;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.LinkProperties;
import android.net.LinkAddress;
import android.view.WindowManager;

public final class MainActivity extends Activity {
    private static final int PICK = 1, SAVE = 2, IMPORT_MOBI = 3, UPDATE_PERMISSION = 4, UPDATE_INSTALL = 5;
    private File pending;
    private File saveSelection;
    private FrameLayout screens;
    private ScrollView converterScreen, historyScreen;
    private Button convertTab, historyTab, change, addMore;
    private float touchX, touchY;
    private static final String[] FORMAT_LABELS = {"EPUB", "MOBI 6 (Kindle 4)", "AZW3", "FB2"};
    private Button choose, convert, save;
    private ImageButton add;
    private ImageButton information;
    private android.animation.ValueAnimator informationPulse;
    private android.graphics.drawable.GradientDrawable informationHalo;
    private android.graphics.drawable.Drawable informationBackground;
    private boolean informationActive;
    private boolean updateNoticeShown;
    private AlertDialog updateDialog, aboutDialog;
    private TextView aboutUpdateStatus;
    private ProgressBar aboutUpdateProgress;
    private boolean forceUpdateNotice;
    private AlertDialog downloadDialog;
    private TextView downloadStatus;
    private ProgressBar downloadProgress;
    private TextView bookInfo, queueCount, queuePosition;
    private File queue;
    private static final class Draft {
        Uri uri;
        File folder;
        String name, title, author, extension = ".epub";
        boolean detect = true, repair = true, dash = true, customized = false;
        Books.Info info;
        long size = -1;
        long added = System.currentTimeMillis();

        org.json.JSONObject json() throws org.json.JSONException {
            return new org.json.JSONObject().put("name", name).put("title", title)
                .put("author", author).put("extension", extension).put("detect", detect)
                .put("repair", repair).put("dash", dash).put("customized", customized)
                .put("added", added);
        }

        static Draft read(File folder) throws Exception {
            Draft draft = new Draft();
            draft.folder = folder;
            org.json.JSONObject data;
            try (InputStream in = new android.util.AtomicFile(new File(folder, "job.json")).openRead()) {
                data = new org.json.JSONObject(new String(Books.read(in, 32768), java.nio.charset.StandardCharsets.UTF_8));
            }
            draft.name = data.getString("name");
            draft.added = data.optLong("added", folder.lastModified());
            draft.size = new File(folder, "book").length();
            draft.title = data.optString("title");
            draft.author = data.optString("author");
            draft.extension = data.optString("extension", ".epub");
            if (!java.util.Arrays.asList(FORMATS).contains(draft.extension)) throw new IOException("Unknown output format.");
            draft.detect = data.optBoolean("detect", true);
            draft.repair = data.optBoolean("repair", true);
            draft.dash = data.optBoolean("dash", true);
            draft.customized = data.optBoolean("customized", false);
            return draft;
        }

        InputStream open(android.content.ContentResolver resolver) throws IOException {
            InputStream input = folder == null ? resolver.openInputStream(uri) : new FileInputStream(new File(folder, "book"));
            if (input == null) throw new IOException("Could not open the book.");
            return input;
        }
    }
    private static final java.util.Set<String> INPUTS = new java.util.HashSet<>(java.util.Arrays.asList(
        ".epub", ".fb2", ".txt", ".mobi", ".azw", ".azw3", ".docx", ".odt", ".rtf", ".html", ".htm", ".pdf"));
    private static final String[] FORMATS = {".epub", ".mobi", ".azw3", ".fb2"};
    private TextView file, status;
    private ProgressBar progress;
    private TextView conversionResult;
    private boolean selecting;
    private final java.util.Set<File> selected = new java.util.LinkedHashSet<>();
    private final android.os.Handler clock = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            updateProgress();
            if (session.busy && session.conversion) clock.postDelayed(this, 250);
        }
    };
    private Button share, importMobi;
    private static final int SURFACE = 0xff171b21;
    private static final int CARD = 0xff222831;
    private static final int INK = 0xffedf1f7;
    private static final int NAVY = 0xffa9c7e9;
    private static final int SECONDARY = 0xffaab7c7;
    private static final int OUTLINE = 0xff3a4553;
    private TextView shareStatus;
    private File library;
    private static final class Session {
        boolean busy;
        boolean conversion;
        long started;
        int done, total;
        long expectedDuration;
        double fraction, engineBase, engineSpan;
        String resultBanner;
        boolean resultSuccess;
        File result;
        final java.util.ArrayList<Draft> drafts = new java.util.ArrayList<>();
        int currentIndex;
        String message;
        MainActivity screen;
        BookServer server;
        boolean checkingUpdate, updateChecked, updateCheckFailed, manualUpdateCheck;
        String updateVersion;
        AppUpdates.Release updateRelease, downloadedRelease;
        UpdateDownload updateDownload;
        boolean downloadingUpdate, verifyingUpdate, installingUpdate, updateFlowVisible;
        long updateBytes, updateTotal;
        File downloadedApk;
        String downloadMessage;
        void stopSharing() {
            if (server != null) server.close();
            server = null;
        }
    }
    private Session session;

    @Override public Object onRetainNonConfigurationInstance() { return session; }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Object previous = getLastNonConfigurationInstance();
        session = previous instanceof Session ? (Session)previous : new Session();
        session.screen = this;
        if (!(previous instanceof Session)) {
            new File(getCacheDir(), "app-updates/update.apk").delete();
            new File(getCacheDir(), "app-updates/update.part").delete();
        }
        library = new File(getFilesDir(), "converted-books");
        queue = new File(getFilesDir(), "queued-books");
        if (state != null) {
            Uri savedSource = state.getParcelable("source");
            String savedFilename = state.getString("filename");
            if (session.drafts.isEmpty() && savedSource != null && savedFilename != null) {
                Draft restored = new Draft();
                restored.uri = savedSource;
                restored.name = savedFilename;
                restored.title = state.getString("draftTitle", "");
                restored.author = state.getString("draftAuthor", "");
                restored.extension = state.getString("draftExtension", ".epub");
                restored.detect = state.getBoolean("draftDetect", true);
                restored.repair = state.getBoolean("draftRepair", true);
                restored.dash = state.getBoolean("draftDash", true);
                restored.size = state.getLong("draftSize", -1);
                restored.added = state.getLong("draftAdded", System.currentTimeMillis());
                session.drafts.add(restored);
                session.currentIndex = 0;
            }
            String requested = state.getString("saveSelection");
            if (requested != null) saveSelection = new File(requested);
            String path = state.getString("pending");
            if (path != null && new File(path).isFile()) session.result = new File(path);
        }
        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(18), dp(12), dp(18), 0);
        shell.setFitsSystemWindows(true);
        shell.setBackgroundColor(SURFACE);
        setContentView(shell);
        applyBars(getWindow());

        LinearLayout header = horizontal();
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(label("Book Converter", 24, INK, true));
        titles.addView(label("Convert books, detect chapters, and fix their layout.", 13, SECONDARY, false));
        TextView supported = label("Input: EPUB, FB2, TXT, MOBI, AZW, AZW3, DOCX, ODT, RTF, HTML, PDF", 12, SECONDARY, false);
        supported.setPadding(0, dp(5), 0, dp(8));
        titles.addView(supported);
        header.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        add = iconButton(R.drawable.ic_add, "Add books", this::addBooks);
        android.graphics.drawable.GradientDrawable circle = shape(NAVY, 24, 0);
        add.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x33263344), circle, null));
        add.setColorFilter(SURFACE);
        information = iconButton(R.drawable.ic_info, "About and help", this::showAbout);
        informationBackground = information.getBackground();
        header.addView(information, actionSize());
        header.addView(add, actionSize());
        shell.addView(header);
        shell.addView(screenTabs());
        screens = new FrameLayout(this);
        LinearLayout.LayoutParams content = new LinearLayout.LayoutParams(-1, 0, 1);
        content.topMargin = dp(16);
        shell.addView(screens, content);
        converterScreen = new ScrollView(this);
        converterScreen.setFillViewport(true);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(0, 0, 0, dp(20));
        converterScreen.addView(layout);
        screens.addView(converterScreen, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout sourceCard = horizontal();
        sourceCard.setGravity(android.view.Gravity.TOP);
        sourceCard.setPadding(dp(12), dp(10), dp(4), dp(10));
        sourceCard.setBackground(shape(CARD, 14, OUTLINE));
        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        file = label("", 16, INK, true);
        file.setMaxLines(2);
        file.setEllipsize(android.text.TextUtils.TruncateAt.END);
        details.addView(file);
        bookInfo = label("", 14, SECONDARY, false);
        bookInfo.setPadding(0, dp(8), 0, 0);
        bookInfo.setLineSpacing(dp(5), 1);
        details.addView(bookInfo);
        queueCount = label("", 14, NAVY, false);
        queueCount.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_books, 0, 0, 0);
        queueCount.setCompoundDrawablePadding(dp(6));
        queueCount.setPadding(0, dp(8), 0, 0);
        details.addView(queueCount);
        queuePosition = label("", 14, SECONDARY, false);
        queuePosition.setPadding(0, dp(4), 0, 0);
        details.addView(queuePosition);
        sourceCard.addView(details, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        addMore = button("Add more", false);
        change = button("Change", false);
        choose = button("Edit", false);
        for (Button action : new Button[]{addMore, change, choose}) {
            LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, dp(48));
            if (actions.getChildCount() > 0) spacing.topMargin = dp(6);
            actions.addView(action, spacing);
        }
        sourceCard.addView(actions, new LinearLayout.LayoutParams(dp(108), -2));
        layout.addView(sourceCard);

        convert = button("Convert books", true);
        LinearLayout.LayoutParams convertSpace = new LinearLayout.LayoutParams(-1, dp(50));
        convertSpace.topMargin = dp(18);
        layout.addView(convert, convertSpace);
        save = button("Save for later", false);
        LinearLayout.LayoutParams saveSpace = new LinearLayout.LayoutParams(-1, -2);
        saveSpace.topMargin = dp(10);
        layout.addView(save, saveSpace);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(NAVY));
        layout.addView(progress);
        status = label("", 14, SECONDARY, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        layout.addView(status);
        conversionResult = label("", 16, INK, true);
        conversionResult.setPadding(dp(12), dp(10), dp(12), dp(10));
        conversionResult.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams resultSpace = new LinearLayout.LayoutParams(-1, -2);
        resultSpace.topMargin = dp(8);
        layout.addView(conversionResult, resultSpace);

        LinearLayout wifi = horizontal();
        TextView wifiLabel = label("Wi-Fi sharing", 16, INK, true);
        wifi.addView(wifiLabel, new LinearLayout.LayoutParams(0, -2, 1));
        share = button("Start", false);
        wifi.addView(share);
        LinearLayout.LayoutParams wifiSpace = new LinearLayout.LayoutParams(-1, -2);
        wifiSpace.topMargin = dp(24);
        layout.addView(wifi, wifiSpace);
        shareStatus = label("", 14, SECONDARY, false);
        shareStatus.setTextIsSelectable(true);
        layout.addView(shareStatus);
        importMobi = button("Add a ready MOBI for Kindle", false);
        layout.addView(importMobi);
        share.setOnClickListener(v -> toggleServer());
        importMobi.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, IMPORT_MOBI);
        });
        choose.setOnClickListener(v -> {
            Draft draft = currentDraft();
            if (draft != null) editDraft(draft);
        });
        change.setOnClickListener(v -> showLoadedBooks());
        addMore.setOnClickListener(v -> addBooks());
        convert.setOnClickListener(v -> requestConvertAll());
        save.setOnClickListener(v -> showSaveLaterChoice());
        refresh();
    }

    @Override protected void onStart() {
        super.onStart();
        updateNoticeShown = false;
        informationActive = true;
        updateInformationIcon();
        checkUpdates(false);
    }

    @Override protected void onStop() {
        informationActive = false;
        stopInformationPulse();
        if (updateDialog != null) {
            updateDialog.dismiss();
            updateDialog = null;
        }
        if (downloadDialog != null) downloadDialog.dismiss();
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        if (session.updateFlowVisible && !session.installingUpdate) showUpdateDownload();
        else showAvailableUpdate();
    }

    private String installedVersion() {
        return BuildConfig.VERSION_NAME;
    }

    private void showAbout() {
        if (aboutDialog != null && aboutDialog.isShowing()) return;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24), dp(12), dp(24), dp(12));
        LinearLayout versionRow = new LinearLayout(this);
        versionRow.setOrientation(LinearLayout.HORIZONTAL);
        versionRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView currentVersion = label("Version " + installedVersion(), 14, INK, true);
        versionRow.addView(currentVersion, new LinearLayout.LayoutParams(-2, -2));
        aboutUpdateStatus = label("", 14, 0xffffd76a, true);
        aboutUpdateStatus.setPadding(dp(8), 0, 0, 0);
        aboutUpdateStatus.setSingleLine(true);
        aboutUpdateStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        aboutUpdateStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        versionRow.addView(aboutUpdateStatus, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(versionRow);
        body.addView(label("Author: TommiLin\n\nConvert books offline, find chapters, and fix contents layout."
            + "\n\nTap + to choose a book, select a format in Edit, and tap Convert now."
            + "\n\nUse Wi-Fi sharing to download finished books from another device on the same network.", 14, INK, false));
        aboutUpdateProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        aboutUpdateProgress.setIndeterminate(true);
        aboutUpdateProgress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(NAVY));
        LinearLayout.LayoutParams progressSpace = new LinearLayout.LayoutParams(-1, dp(8));
        progressSpace.topMargin = dp(10);
        body.addView(aboutUpdateProgress, progressSpace);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        aboutDialog = new AlertDialog.Builder(this).setTitle("About Book Converter")
            .setView(scroll)
            .setNeutralButton("Links", (dialog, button) -> showHelpLinks())
            .setNegativeButton("Close", null)
            .setPositiveButton("Check for updates", null).create();
        aboutDialog.setOnDismissListener(dialog -> {
            aboutDialog = null;
            aboutUpdateStatus = null;
            aboutUpdateProgress = null;
        });
        aboutDialog.show();
        aboutDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (session.updateVersion != null) startUpdateDownload();
            else checkUpdates(true);
        });
        refreshAboutUpdates();
        updateInformationIcon();
    }

    private void refreshAboutUpdates() {
        if (aboutDialog == null || !aboutDialog.isShowing()) return;
        aboutUpdateProgress.setVisibility(session.checkingUpdate ? View.VISIBLE : View.INVISIBLE);
        String message = session.checkingUpdate ? "Checking for updates…"
            : session.updateCheckFailed ? "Couldn’t check for updates. Try again."
            : session.updateVersion != null ? "Version " + session.updateVersion + " is available."
            : session.updateChecked ? "You’re up to date · Version " + installedVersion() : "";
        String rowMessage = session.updateVersion != null ? "Available: " + session.updateVersion
            : session.updateCheckFailed ? "Update check failed"
            : session.checkingUpdate ? "Checking…"
            : session.updateChecked ? "Up to date" : "";
        aboutUpdateStatus.setText(rowMessage);
        aboutUpdateStatus.setTextColor(session.updateVersion != null ? 0xffffd76a
            : session.updateCheckFailed ? 0xffffc18a : session.updateChecked ? 0xff72d6a0 : SECONDARY);
        aboutUpdateStatus.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        Button action = aboutDialog.getButton(AlertDialog.BUTTON_POSITIVE);
        action.setEnabled(!session.checkingUpdate);
        action.setText(session.checkingUpdate ? "Check for updates"
            : session.updateVersion != null ? "Download & install"
            : session.updateCheckFailed ? "Retry" : "Check for updates");
    }

    private void showHelpLinks() {
        String[] links = {"Full README", "GitHub repository", "Author profile", "Release history"};
        new AlertDialog.Builder(this).setTitle("Help and links").setItems(links, (dialog, index) -> {
            if (index == 0) showReadme();
            else if (index == 1) openLink(AppUpdates.REPO);
            else if (index == 2) openLink("https://github.com/TommiLin");
            else openLink(AppUpdates.RELEASES);
        }).setNegativeButton("Back", (dialog, button) -> showAbout()).show();
    }

    private void showReadme() {
        try (InputStream in = getAssets().open("README.md")) {
            String readme = new String(Books.read(in, 128 * 1024), java.nio.charset.StandardCharsets.UTF_8);
            TextView text = label(readme, 14, INK, false);
            text.setPadding(dp(20), dp(8), dp(20), dp(12));
            text.setTextIsSelectable(true);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(text);
            new AlertDialog.Builder(this).setTitle("Full README").setView(scroll)
                .setNeutralButton("GitHub README", (dialog, button) -> openLink(AppUpdates.REPO + "#readme"))
                .setPositiveButton("Close", null).show();
        } catch (IOException error) {
            openLink(AppUpdates.REPO + "#readme");
        }
    }

    private void openLink(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException error) {
            new AlertDialog.Builder(this).setTitle("Open in a browser").setMessage(url)
                .setPositiveButton("Close", null).show();
        }
    }

    private void checkUpdates(boolean manual) {
        if (manual) session.manualUpdateCheck = true;
        if (session.checkingUpdate) {
            refreshAboutUpdates();
            return;
        }
        session.checkingUpdate = true;
        refreshAboutUpdates();
        String installed = installedVersion();
        new Thread(() -> {
            AppUpdates.Release release = null;
            boolean available = true;
            try {
                release = AppUpdates.latestRelease(installed);
            } catch (Exception error) {
                available = false;
            }
            AppUpdates.Release found = release;
            String update = found == null ? null : found.version;
            boolean reachable = available;
            runOnUiThread(() -> {
                session.checkingUpdate = false;
                session.updateChecked = true;
                session.updateCheckFailed = !reachable;
                boolean requestedManually = session.manualUpdateCheck;
                session.manualUpdateCheck = false;
                MainActivity current = session.screen;
                if (reachable) {
                    session.updateVersion = update;
                    session.updateRelease = found;
                }
                if (current == null || current.isFinishing()) return;
                if (requestedManually) current.updateNoticeShown = true;
                current.updateInformationIcon();
                current.refreshAboutUpdates();
                if (!requestedManually && session.updateVersion != null
                    && (current.aboutDialog == null || !current.aboutDialog.isShowing())) {
                    current.showAvailableUpdate();
                }
            });
        }, "check-updates").start();
    }

    private void stopInformationPulse() {
        if (informationPulse != null) {
            informationPulse.cancel();
            informationPulse = null;
        }
        if (informationHalo != null) informationHalo.setAlpha(0);
    }

    private void updateInformationIcon() {
        if (information == null) return;
        String version = session.updateVersion;
        android.content.SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        if (version != null && aboutDialog != null && aboutDialog.isShowing()) {
            preferences.edit().putString("viewed_update_version", version).apply();
        }
        boolean available = version != null
            && !version.equals(preferences.getString("skipped_update_version", ""));
        information.setColorFilter(available ? 0xffffd76a : NAVY);
        information.setContentDescription(available ? "About: update available" : "About and help");
        boolean animationsEnabled = android.os.Build.VERSION.SDK_INT >= 26
            ? android.animation.ValueAnimator.areAnimatorsEnabled()
            : android.provider.Settings.Global.getFloat(getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
        boolean pulse = available && informationActive && animationsEnabled
            && !version.equals(preferences.getString("viewed_update_version", ""));
        if (!pulse) {
            stopInformationPulse();
            return;
        }
        if (informationPulse != null) return;
        if (informationHalo == null) {
            informationHalo = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x66ffd76a, 0x00ffd76a});
            informationHalo.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            informationHalo.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
            informationHalo.setGradientRadius(dp(24));
            information.setBackground(new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{informationHalo, informationBackground}));
        }
        informationPulse = android.animation.ValueAnimator.ofInt(25, 210);
        informationPulse.setDuration(1800);
        informationPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        informationPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        informationPulse.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        informationPulse.addUpdateListener(animation -> informationHalo.setAlpha((Integer) animation.getAnimatedValue()));
        informationPulse.start();
    }

    private void showAvailableUpdate() {
        if (session == null || session.updateVersion == null || isFinishing() || !hasWindowFocus()
                || session.updateFlowVisible || session.downloadingUpdate || session.installingUpdate
                || (aboutDialog != null && aboutDialog.isShowing())
                || (updateDialog != null && updateDialog.isShowing())) return;
        String version = session.updateVersion;
        boolean skipped = version.equals(getPreferences(MODE_PRIVATE).getString("skipped_update_version", ""));
        if (!forceUpdateNotice && (updateNoticeShown || skipped)) return;
        forceUpdateNotice = false;
        updateNoticeShown = true;
        updateDialog = new AlertDialog.Builder(this).setTitle("Update available")
            .setMessage("Version " + version + " is available on GitHub. Installed: " + installedVersion() + ".")
            .setNegativeButton("Close", null)
            .setNeutralButton("Skip this version", (dialog, button) -> {
                getPreferences(MODE_PRIVATE).edit().putString("skipped_update_version", version).apply();
                updateInformationIcon();
            })
            .setPositiveButton("Download & install", (dialog, button) -> startUpdateDownload())
            .create();
        updateDialog.setOnDismissListener(dialog -> updateDialog = null);
        updateDialog.show();
    }

    private void startUpdateDownload() {
        if (session.busy) {
            Toast.makeText(this, "Finish the current book operation before updating.", Toast.LENGTH_LONG).show();
            return;
        }
        if (aboutDialog != null) aboutDialog.dismiss();
        session.updateFlowVisible = true;
        if (session.updateRelease == null || session.updateRelease.version.equals(session.updateVersion)) {
            session.updateRelease = null;
        }
        if (session.downloadingUpdate || session.verifyingUpdate || session.downloadedApk != null) {
            showUpdateDownload();
            return;
        }
        session.downloadingUpdate = true;
        session.updateBytes = 0;
        session.updateTotal = 0;
        session.downloadMessage = "Preparing download…";
        UpdateDownload task = new UpdateDownload();
        session.updateDownload = task;
        AppUpdates.Release cached = session.updateRelease;
        File folder = new File(getCacheDir(), "app-updates");
        showUpdateDownload();
        new Thread(() -> {
            File apk = null;
            AppUpdates.Release release = null;
            String error = null;
            try {
                release = cached == null ? AppUpdates.latestRelease(installedVersion()) : cached;
                if (release == null) throw new IOException("No newer update is available. Check for updates again.");
                if (release.version.equals(installedVersion()))
                    throw new IOException("No newer update is available. Check for updates again.");
                final long[] lastProgress = {0};
                apk = task.download(release, folder, (bytes, total) -> {
                    long now = android.os.SystemClock.elapsedRealtime();
                    if (bytes != total && now - lastProgress[0] < 200) return;
                    lastProgress[0] = now;
                    runOnUiThread(() -> {
                        if (task.cancelled.get()) return;
                        session.updateBytes = bytes;
                        session.updateTotal = total;
                        session.downloadMessage = bytes == total ? "Verifying update…" : "Downloading update…";
                        if (session.screen != null) session.screen.refreshUpdateDownload();
                    });
                });
                UpdateApk.verify(getApplicationContext(), apk, release.version);
            } catch (Exception failure) {
                error = failure.getMessage() == null ? "Could not download the update. Try again." : failure.getMessage();
            }
            File downloaded = apk;
            AppUpdates.Release downloadedRelease = release;
            String failure = error;
            runOnUiThread(() -> {
                session.downloadingUpdate = false;
                session.updateDownload = null;
                if (task.cancelled.get() || failure != null) {
                    if (downloaded != null) downloaded.delete();
                    session.downloadMessage = task.cancelled.get() ? "Download cancelled." : failure;
                } else {
                    session.downloadedApk = downloaded;
                    session.downloadedRelease = downloadedRelease;
                    session.downloadMessage = "Update verified and ready to install.";
                }
                MainActivity current = session.screen;
                if (current == null || current.isFinishing()) return;
                current.refreshUpdateDownload();
                if (!task.cancelled.get() && failure == null && current.informationActive)
                    current.installDownloadedUpdate();
            });
        }, "download-app-update").start();
    }

    private void showUpdateDownload() {
        if (isFinishing() || !session.updateFlowVisible) return;
        if (downloadDialog != null && downloadDialog.isShowing()) {
            refreshUpdateDownload();
            return;
        }
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24), dp(16), dp(24), dp(16));
        downloadStatus = label("", 15, INK, false);
        downloadStatus.setMinLines(3);
        body.addView(downloadStatus);
        downloadProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        downloadProgress.setMax(1000);
        downloadProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(NAVY));
        downloadProgress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(NAVY));
        body.addView(downloadProgress, new LinearLayout.LayoutParams(-1, dp(12)));
        downloadDialog = new AlertDialog.Builder(this).setTitle("Application update").setView(body)
            .setPositiveButton("Install update", null).setNegativeButton("Close", null)
            .setNeutralButton("GitHub", (dialog, button) -> {
                session.updateFlowVisible = false;
                openLink(AppUpdates.RELEASES);
            }).create();
        downloadDialog.setCancelable(false);
        downloadDialog.setOnDismissListener(dialog -> {
            downloadDialog = null;
            downloadStatus = null;
            downloadProgress = null;
        });
        downloadDialog.show();
        downloadDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (session.downloadedApk != null) installDownloadedUpdate();
            else startUpdateDownload();
        });
        downloadDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            if (session.updateDownload != null) session.updateDownload.cancel();
            session.updateFlowVisible = false;
            downloadDialog.dismiss();
        });
        refreshUpdateDownload();
    }

    private void refreshUpdateDownload() {
        if (downloadDialog == null || !downloadDialog.isShowing()) return;
        boolean working = session.downloadingUpdate || session.verifyingUpdate;
        String message = session.downloadMessage == null ? "Update is ready to download." : session.downloadMessage;
        if (session.updateTotal > 0) message += String.format(Locale.ROOT,
            "\n%.1f / %.1f MB · %d%%", session.updateBytes / 1048576.0,
            session.updateTotal / 1048576.0, session.updateBytes * 100 / session.updateTotal);
        downloadStatus.setText(message);
        downloadProgress.setVisibility(working ? View.VISIBLE : View.INVISIBLE);
        downloadProgress.setIndeterminate(session.verifyingUpdate || session.updateTotal <= 0
            || session.updateBytes == session.updateTotal);
        if (session.updateTotal > 0) downloadProgress.setProgress((int)(session.updateBytes * 1000 / session.updateTotal));
        downloadDialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!working && !session.installingUpdate);
        downloadDialog.getButton(AlertDialog.BUTTON_POSITIVE).setText(session.downloadedApk == null ? "Retry" : "Install update");
        downloadDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(!session.verifyingUpdate);
        downloadDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText(session.downloadingUpdate ? "Cancel" : "Close");
        downloadDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(!working);
    }

    private void installDownloadedUpdate() {
        if (session.downloadedApk == null || session.downloadedRelease == null || session.verifyingUpdate) return;
        if (session.busy) {
            session.downloadMessage = "Finish the current book operation, then tap Install update.";
            showUpdateDownload();
            return;
        }
        session.updateFlowVisible = true;
        session.verifyingUpdate = true;
        session.downloadMessage = "Checking update before installation…";
        showUpdateDownload();
        File apk = session.downloadedApk;
        String version = session.downloadedRelease.version;
        new Thread(() -> {
            String error = null;
            try { UpdateApk.verify(getApplicationContext(), apk, version); }
            catch (Exception failure) { error = failure.getMessage(); }
            String failure = error;
            runOnUiThread(() -> {
                session.verifyingUpdate = false;
                MainActivity current = session.screen;
                if (failure != null) {
                    apk.delete();
                    session.downloadedApk = null;
                    session.downloadMessage = failure;
                } else session.downloadMessage = "Update verified and ready to install.";
                if (current == null || current.isFinishing()) return;
                if (failure != null || !current.informationActive) current.refreshUpdateDownload();
                else current.launchUpdateInstaller();
            });
        }, "verify-app-update").start();
    }

    private void launchUpdateInstaller() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                session.installingUpdate = true;
                startActivityForResult(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())), UPDATE_PERMISSION);
            } else {
                Uri uri = Uri.parse("content://" + getPackageName() + ".updates/update.apk");
                Intent install = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive");
                install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                install.setClipData(android.content.ClipData.newRawUri("Application update", uri));
                session.installingUpdate = true;
                startActivityForResult(install, UPDATE_INSTALL);
            }
            if (downloadDialog != null) downloadDialog.dismiss();
        } catch (Exception error) {
            session.installingUpdate = false;
            session.downloadMessage = "Could not open the Android installer. You can download the update from GitHub.";
            showUpdateDownload();
        }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) showAvailableUpdate();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        Draft draft = currentDraft();
        state.putParcelable("source", draft == null ? null : draft.uri);
        if (saveSelection != null) state.putString("saveSelection", saveSelection.getAbsolutePath());
        state.putString("filename", draft == null ? null : draft.name);
        if (session.result != null) state.putString("pending", session.result.getAbsolutePath());
        if (draft != null) {
            state.putString("draftTitle", draft.title);
            state.putString("draftAuthor", draft.author);
            state.putString("draftExtension", draft.extension);
            state.putBoolean("draftDetect", draft.detect);
            state.putBoolean("draftRepair", draft.repair);
            state.putBoolean("draftDash", draft.dash);
            state.putLong("draftSize", draft.size);
            state.putLong("draftAdded", draft.added);
        }
    }

    @Override protected void onDestroy() {
        clock.removeCallbacks(tick);
        closeHistory();
        if (session.screen == this) session.screen = null;
        if (isFinishing()) {
            session.stopSharing();
            if (session.updateDownload != null) session.updateDownload.cancel();
        }
        super.onDestroy();
    }

    private Draft currentDraft() {
        if (session.drafts.isEmpty()) return null;
        if (session.currentIndex < 0) session.currentIndex = 0;
        if (session.currentIndex >= session.drafts.size()) session.currentIndex = session.drafts.size() - 1;
        return session.drafts.get(session.currentIndex);
    }

    private void removeFromQueue(Draft draft) {
        int index = session.drafts.indexOf(draft);
        if (index < 0) return;
        session.drafts.remove(index);
        if (index < session.currentIndex) session.currentIndex--;
        if (session.currentIndex >= session.drafts.size())
            session.currentIndex = Math.max(0, session.drafts.size() - 1);
    }

    private void refresh() {
        pending = session.result;
        Draft draft = currentDraft();
        file.setText(draft == null ? "No books loaded"
            : draft.title == null || draft.title.isEmpty() ? displayTitle(draft.name) : draft.title);
        file.setContentDescription(draft == null ? null : draft.name);
        bookInfo.setText(summary(draft));
        int count = session.drafts.size();
        queueCount.setText(count == 0 ? "No books added" : count == 1 ? "1 book added" : count + " books added");
        queuePosition.setText(draft == null ? "" : "Book " + (session.currentIndex + 1) + " of " + count);
        queuePosition.setVisibility(draft == null ? View.GONE : View.VISIBLE);
        status.setText(session.message == null ? "" : session.message);
        addMore.setEnabled(!session.busy);
        choose.setEnabled(!session.busy && draft != null);
        change.setEnabled(!session.busy && draft != null);
        add.setEnabled(!session.busy);
        convert.setText(count == 0 ? "Convert books" : "Convert " + count + (count == 1 ? " book" : " books"));
        convert.setEnabled(!session.busy && count > 0);
        save.setEnabled(!session.busy && count > 0);
        conversionResult.setVisibility(session.resultBanner == null ? View.GONE : View.VISIBLE);
        conversionResult.setText(session.resultBanner);
        conversionResult.setBackground(shape(session.resultSuccess ? 0xff214036 : 0xff49362e, 12, OUTLINE));
        updateProgress();
        clock.removeCallbacks(tick);
        if (session.busy && session.conversion) clock.postDelayed(tick, 250);
        importMobi.setEnabled(!session.busy);
        boolean serving = session.server != null;
        share.setText(serving ? "Stop" : "Start");
        share.setContentDescription(serving ? "Stop Wi-Fi sharing" : "Start Wi-Fi sharing");
        shareStatus.setText(serving ? "Open on the Kindle browser while both devices are on the same Wi-Fi:\n"
            + session.server.url()
            : "Share books with devices on the same Wi-Fi.");
        if (serving) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == UPDATE_PERMISSION || request == UPDATE_INSTALL) {
            session.installingUpdate = false;
            session.updateFlowVisible = true;
            if (request == UPDATE_PERMISSION && (android.os.Build.VERSION.SDK_INT < 26
                    || getPackageManager().canRequestPackageInstalls())) installDownloadedUpdate();
            else {
                session.downloadMessage = request == UPDATE_PERMISSION
                    ? "Installation permission was not granted. Tap Install update to try again."
                    : "Update is ready. If installation was cancelled, tap Install update to try again.";
                showUpdateDownload();
            }
            return;
        }
        File requestedSave = request == SAVE ? saveSelection : null;
        if (request == SAVE) saveSelection = null;
        if (result != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        android.content.ClipData multi = request == PICK ? data.getClipData() : null;
        boolean hasMultiple = multi != null && multi.getItemCount() > 0;
        if (uri == null && !hasMultiple) return;
        if (request == IMPORT_MOBI) {
            String name = displayName(uri);
            run("Adding MOBI…", () -> importMobi(uri, name));
        } else if (request == PICK) {
            java.util.ArrayList<Uri> pickedUris = new java.util.ArrayList<>();
            if (multi != null) {
                for (int i = 0; i < multi.getItemCount(); i++) {
                    Uri picked = multi.getItemAt(i).getUri();
                    if (picked != null) pickedUris.add(picked);
                }
            } else if (uri != null) {
                pickedUris.add(uri);
            }
            java.util.ArrayList<Draft> added = new java.util.ArrayList<>();
            int skipped = 0;
            for (Uri picked : pickedUris) {
                String pickedName = displayName(picked);
                if (pickedName == null || !INPUTS.contains(extensionOf(pickedName))) {
                    skipped++;
                    continue;
                }
                Draft draft = new Draft();
                draft.uri = picked;
                draft.name = pickedName;
                added.add(draft);
            }
            if (added.isEmpty()) {
                session.message = "Choose one of the supported input formats.";
                refresh();
                return;
            }
            session.result = null;
            int firstAdded = session.drafts.size();
            session.drafts.addAll(added);
            session.currentIndex = firstAdded;
            int skippedCount = skipped;
            run("Reading book details…", () -> {
                java.util.ArrayList<Draft> failed = new java.util.ArrayList<>();
                String firstError = "";
                int ready = 0;
                for (Draft draft : added) {
                    try {
                        draft.size = fileSize(draft.uri);
                        File normalized = normalizeDraft(draft);
                        try (InputStream in = normalized == null ? draft.open(getContentResolver()) : new FileInputStream(normalized)) {
                            draft.info = Books.inspect(in, normalized == null ? draft.name : "book.epub");
                            draft.title = fallbackTitle(draft, draft.info.title);
                            draft.author = draft.info.author;
                            if (extensionOf(draft.name).equals(".docx") &&
                                    ("Unknown".equalsIgnoreCase(draft.author) || "AVS Office Studio".equalsIgnoreCase(draft.author)))
                                draft.author = "";
                        } finally {
                            if (normalized != null) normalized.delete();
                        }
                        ready++;
                    } catch (Exception error) {
                        failed.add(draft);
                        if (firstError.isEmpty())
                            firstError = error.getMessage() == null ? "Could not read book details." : error.getMessage();
                    }
                }
                for (Draft draft : failed) removeFromQueue(draft);
                if (ready == 0) throw new IOException(firstError);
                if (ready == added.size()) {
                    String base = added.size() == 1 ? "Added 1 book. Ready to convert."
                        : "Added " + added.size() + " books. Ready to convert.";
                    return skippedCount == 0 ? base : base + " Skipped " + skippedCount + " unsupported file(s).";
                }
                return "Added " + ready + " of " + added.size() + " books. " + firstError;
            });
        } else if (request == SAVE && requestedSave != null) {
            File resultFile = requestedSave;
            run("Saving book…", () -> {
                try (InputStream in = new FileInputStream(resultFile);
                     OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new IOException("Could not open the selected destination.");
                    byte[] bytes = new byte[8192];
                    int count;
                    while ((count = in.read(bytes)) != -1) out.write(bytes, 0, count);
                }
                return "Book saved.";
            });
        }
    }

    private static String formatLabel(String extension) {
        int index = java.util.Arrays.asList(FORMATS).indexOf(extension);
        return index >= 0 ? FORMAT_LABELS[index] : extension;
    }

    private String individualSettingsSummary(java.util.List<Draft> drafts, int customized) {
        int count = drafts.size();
        StringBuilder out = new StringBuilder();
        out.append(customized).append(" of ").append(count)
            .append(count == 1 ? " book has" : " books have").append(" individual settings:");
        int shown = Math.min(count, 6);
        for (int i = 0; i < shown; i++) {
            Draft draft = drafts.get(i);
            String name = draft.title == null || draft.title.isEmpty() ? displayTitle(draft.name) : draft.title;
            out.append("\n").append(name).append(" — ").append(formatLabel(draft.extension));
        }
        if (count > shown) out.append("\n…and ").append(count - shown).append(" more");
        return out.toString();
    }

    private void showChoiceSheet(String sectionTitle, String title, String message,
                                 String firstLabel, Runnable firstAction,
                                 String secondLabel, Runnable secondAction) {
        Dialog sheet = new Dialog(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(10), dp(18), dp(18));
        content.setBackground(shape(CARD, 22, OUTLINE));
        View handle = new View(this);
        handle.setBackground(shape(SECONDARY, 2, 0));
        LinearLayout.LayoutParams grip = new LinearLayout.LayoutParams(dp(36), dp(4));
        grip.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        content.addView(handle, grip);
        content.addView(section(sectionTitle));
        content.addView(label(title, 22, INK, true));
        TextView description = label(message, 14, SECONDARY, false);
        description.setPadding(0, dp(6), 0, dp(12));
        description.setLineSpacing(dp(3), 1);
        content.addView(description);
        Button first = button(firstLabel, true);
        first.setOnClickListener(v -> {
            sheet.dismiss();
            firstAction.run();
        });
        content.addView(first, new LinearLayout.LayoutParams(-1, dp(48)));
        Button second = button(secondLabel, false);
        second.setOnClickListener(v -> {
            sheet.dismiss();
            secondAction.run();
        });
        LinearLayout.LayoutParams secondSpace = new LinearLayout.LayoutParams(-1, dp(48));
        secondSpace.topMargin = dp(6);
        content.addView(second, secondSpace);
        Button cancel = button("Cancel", false);
        cancel.setFocusableInTouchMode(true);
        cancel.setOnClickListener(v -> sheet.dismiss());
        LinearLayout.LayoutParams cancelSpace = new LinearLayout.LayoutParams(-1, dp(48));
        cancelSpace.topMargin = dp(2);
        content.addView(cancel, cancelSpace);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        sheet.setContentView(scroll);
        cancel.requestFocus();
        sheet.show();
        android.view.Window window = sheet.getWindow();
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setGravity(android.view.Gravity.BOTTOM);
        window.setLayout(-1, -2);
    }

    private void requestConvertAll() {
        if (session.busy || session.drafts.isEmpty()) return;
        int customized = 0;
        for (Draft draft : session.drafts) if (draft.customized) customized++;
        if (customized == 0) {
            showCommonConversionSettings();
            return;
        }
        int count = session.drafts.size();
        showChoiceSheet("INDIVIDUAL SETTINGS",
            "Convert " + count + (count == 1 ? " book" : " books"),
            individualSettingsSummary(session.drafts, customized),
            "Convert with individual settings", this::startConvertAllDrafts,
            "Set one format for all", this::showCommonConversionSettings);
    }

    private void showCommonConversionSettings() {
        if (session.busy || session.drafts.isEmpty()) return;
        showCommonConversionSettings(session.drafts, this::startConvertAllDrafts);
    }

    private void showCommonConversionSettings(java.util.List<Draft> targets, Runnable onConfirm) {
        if (targets.isEmpty()) return;
        Draft base = targets == session.drafts ? currentDraft() : targets.get(0);
        if (base == null) base = targets.get(0);
        final Draft source = base;
        final java.util.List<Draft> books = new java.util.ArrayList<>(targets);
        int count = books.size();
        Dialog sheet = new Dialog(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(10), dp(18), dp(18));
        content.setBackground(shape(CARD, 22, OUTLINE));
        View handle = new View(this);
        handle.setBackground(shape(SECONDARY, 2, 0));
        LinearLayout.LayoutParams grip = new LinearLayout.LayoutParams(dp(36), dp(4));
        grip.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        content.addView(handle, grip);
        content.addView(section("CONVERSION SETTINGS"));
        content.addView(label("Apply to all " + count + (count == 1 ? " book" : " books"), 22, INK, true));
        content.addView(section("Output format"));
        Spinner output = new Spinner(this);
        ArrayAdapter<String> choices = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, FORMAT_LABELS);
        output.setAdapter(choices);
        output.setSelection(Math.max(0, java.util.Arrays.asList(FORMATS).indexOf(source.extension)));
        content.addView(output, new LinearLayout.LayoutParams(-1, dp(48)));
        CheckBox detect = option(content, "Detect chapters when no contents are listed", source.detect);
        CheckBox repair = option(content, "Fix contents layout", source.repair);
        CheckBox dash = option(content, "Add a dash before chapter names", source.dash);
        TextView example = label("Example: Chapter 1 → — Chapter 1", 13, SECONDARY, false);
        example.setPadding(dp(12), 0, 0, dp(10));
        content.addView(example);
        LinearLayout buttons = horizontal();
        Button confirm = button("Convert " + count + (count == 1 ? " book" : " books"), true);
        confirm.setOnClickListener(v -> {
            String selectedFormat = FORMATS[output.getSelectedItemPosition()];
            boolean selectedDetect = detect.isChecked();
            boolean selectedRepair = repair.isChecked();
            boolean selectedDash = dash.isChecked();
            try {
                for (Draft draft : books) {
                    draft.extension = selectedFormat;
                    draft.detect = selectedDetect;
                    draft.repair = selectedRepair;
                    draft.dash = selectedDash;
                    draft.customized = false;
                    if (draft.folder != null)
                        writeTextFile(new File(draft.folder, "job.json"), draft.json().toString());
                }
            } catch (Exception error) {
                new AlertDialog.Builder(this).setMessage("Could not save conversion settings: "
                    + (error.getMessage() == null ? "unknown error" : error.getMessage()))
                    .setPositiveButton("Close", null).show();
                return;
            }
            sheet.dismiss();
            onConfirm.run();
        });
        Button cancel = button("Cancel", false);
        cancel.setFocusableInTouchMode(true);
        cancel.setOnClickListener(v -> sheet.dismiss());
        buttons.addView(confirm, new LinearLayout.LayoutParams(0, dp(48), 2));
        LinearLayout.LayoutParams cancelSpace = new LinearLayout.LayoutParams(0, dp(48), 1);
        cancelSpace.leftMargin = dp(8);
        buttons.addView(cancel, cancelSpace);
        content.addView(buttons);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        sheet.setContentView(scroll);
        cancel.requestFocus();
        sheet.show();
        android.view.Window window = sheet.getWindow();
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setGravity(android.view.Gravity.BOTTOM);
        window.setLayout(-1, -2);
    }

    private void startConvertAllDrafts() {
        if (session.busy || session.drafts.isEmpty()) return;
        final java.util.ArrayList<Draft> books = new java.util.ArrayList<>(session.drafts);
        long forecast = 0;
        for (Draft draft : books)
            forecast += ConversionEstimate.initial(draft.size, extensionOf(draft.name), draft.extension);
        session.result = null;
        runConversion(books.size(), forecast, () -> {
            int ok = 0;
            String firstError = "";
            for (int i = 0; i < books.size(); i++) {
                Draft draft = books.get(i);
                final int index = i;
                runOnUiThread(() -> session.done = index);
                try {
                    exportDraft(draft);
                    ok++;
                    removeFromQueue(draft);
                } catch (Exception | LinkageError error) {
                    if (firstError.isEmpty())
                        firstError = error.getMessage() == null ? "Check the book and try again." : error.getMessage();
                }
                final int processed = i + 1;
                runOnUiThread(() -> {
                    session.done = processed;
                    if (session.screen != null) session.screen.updateProgress();
                });
            }
            if (ok != books.size())
                throw new IOException(ok + " of " + books.size() + " books converted. " + firstError);
            return ok == 1 ? "1 book added to History." : ok + " books added to History.";
        });
    }

    private void convertDraft(Draft draft) {
        runConversion(1, ConversionEstimate.initial(draft.size, extensionOf(draft.name), draft.extension), () -> {
            String result = exportDraft(draft);
            removeFromQueue(draft);
            return result;
        });
    }

    private static String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot).toLowerCase(Locale.ROOT);
    }

    private static String fallbackTitle(Draft draft, String title) {
        String value = title == null ? "" : title.trim();
        if (value.isEmpty() || value.equalsIgnoreCase("Unknown") || value.matches("(?i)(?:source|prepared)-[0-9]+(?:\\.[a-z0-9]+)?"))
            return draft.name.substring(0, draft.name.length() - extensionOf(draft.name).length());
        return value;
    }

    private android.util.AtomicFile preparedHistoryBook(File book) {
        return new android.util.AtomicFile(new File(book.getParentFile(), book.getName() + ".prepared"));
    }

    private File readPreparedBook(File book) throws IOException {
        if (!book.getParentFile().equals(library)) return null;
        android.util.AtomicFile cached = preparedHistoryBook(book);
        if (!cached.getBaseFile().isFile()) return null;
        File temporary = File.createTempFile("prepared-history-", ".epub", getCacheDir());
        try {
            try (InputStream in = cached.openRead(); OutputStream out = new FileOutputStream(temporary)) {
                copyBook(in, out);
            }
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(temporary)) {
                if (zip.getEntry("META-INF/container.xml") == null) throw new IOException("Invalid cached book.");
            }
            return temporary;
        } catch (IOException error) {
            temporary.delete();
            cached.delete();
            return null;
        }
    }

    private static void copyBook(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[8192];
        int count;
        while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
    }

    private void cachePreparedBook(File book, File epub) throws IOException {
        android.util.AtomicFile cached = preparedHistoryBook(book);
        FileOutputStream out = null;
        try (InputStream in = new FileInputStream(epub)) {
            out = cached.startWrite();
            copyBook(in, out);
            cached.finishWrite(out);
        } catch (IOException error) {
            if (out != null) cached.failWrite(out);
            throw error;
        }
    }

    private File normalizeDraft(Draft draft) throws Exception {
        if (draft.folder == null && draft.uri != null && "file".equals(draft.uri.getScheme())) {
            File cached = readPreparedBook(new File(draft.uri.getPath()));
            if (cached != null) return cached;
        }
        String extension = extensionOf(draft.name);
        if (extension.equals(".epub") || extension.equals(".fb2") || extension.equals(".txt")) return null;
        File input = File.createTempFile("source-", extension, getCacheDir());
        File epub = null;
        File prepared = null;
        boolean success = false;
        try {
            try (InputStream in = draft.open(getContentResolver());
                 OutputStream out = new FileOutputStream(input)) {
                byte[] buffer = new byte[8192];
                int size;
                long bytes = 0;
                while ((size = in.read(buffer)) != -1) {
                    bytes += size;
                    if (bytes > Books.LIMIT) throw new IOException("This book exceeds the size limit.");
                    out.write(buffer, 0, size);
                }
            }
            if (extension.equals(".docx")) {
                prepared = File.createTempFile("prepared-", ".docx", getCacheDir());
                DocxPreparation.prepare(input, prepared, fallbackTitle(draft, null), draft.detect);
            }
            epub = File.createTempFile("normalized-", ".epub", getCacheDir());
            KindleExport.toEpub(this, prepared == null ? input : prepared, epub);
            success = true;
            return epub;
        } finally {
            input.delete();
            if (prepared != null) prepared.delete();
            if (!success && epub != null) epub.delete();
        }
    }

    private String exportDraft(Draft draft) throws Exception {
        enginePhase(0, 0.25);
        String name = draft.name;
        String extension = draft.extension;
        prepareLibrary();
        File epub = File.createTempFile("repair-", ".epub", getCacheDir());
        File export = null;
        File normalized = null;
        try {
            normalized = normalizeDraft(draft);
            enginePhase(0.25, 0.1);
            int links;
            try (InputStream in = normalized == null ? draft.open(getContentResolver()) : new FileInputStream(normalized);
                 OutputStream out = new FileOutputStream(epub)) {
                if (in == null) throw new IOException("Could not open the selected book.");
                links = Books.convert(in, out, normalized == null ? name : "book.epub", draft.dash, draft.detect, draft.repair, fallbackTitle(draft, draft.title), draft.author);
            }
            enginePhase(0.35, 0.6);
            export = File.createTempFile("converted-", extension, getCacheDir());
            if (".epub".equals(extension)) {
                try (InputStream in = new FileInputStream(epub);
                     OutputStream out = new FileOutputStream(export)) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                }
            } else {
                exportBook(epub, export, extension);
            }
            enginePhase(0.95, 0.05);
            String outputName = fallbackTitle(draft, draft.title);
            session.result = store(export, outputName + "_clean", extension);
            try {
                saveConvertedBook(session.result, epub);
            } catch (Exception failure) {
                deleteHistoryBook(session.result);
                session.result = null;
                throw failure;
            }
            if (draft.folder != null) {
                File parent = draft.folder.getParentFile();
                if (removeDraft(draft.folder)) cleanupEmptyBatch(parent);
            }
            String label = extension.substring(1).toUpperCase(Locale.ROOT);
            return links > 0 ? label + " ready. Contents entries: " + links
                : label + " ready. This book has no chapters.";
        } finally {
            epub.delete();
            if (normalized != null) normalized.delete();
            if (export != null) export.delete();
        }
    }

    private void addBooks() {
        if (session.busy) return;
        closeHistory();
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, PICK);
    }

    private void showLoadedBooks() {
        if (session.busy || session.drafts.isEmpty()) return;
        Dialog listDialog = new Dialog(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(16), dp(18), dp(14));
        content.setBackground(shape(CARD, 22, OUTLINE));
        content.addView(label("Loaded books (" + session.drafts.size() + ")", 22, INK, true));
        ScrollView scroll = new ScrollView(this);
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        for (Draft draft : new java.util.ArrayList<>(session.drafts)) {
            LinearLayout row = horizontal();
            row.setBackground(shape(draft == currentDraft() ? 0xff26394e : CARD, 14, draft == currentDraft() ? NAVY : OUTLINE));
            row.setPadding(dp(14), dp(8), dp(4), dp(8));
            LinearLayout details = new LinearLayout(this);
            details.setOrientation(LinearLayout.VERTICAL);
            String name = draft.title == null || draft.title.isEmpty() ? displayTitle(draft.name) : draft.title;
            TextView title = label(name, 16, INK, true);
            title.setMaxLines(1);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            details.addView(title);
            String input = extensionOf(draft.name).replace(".", "").toUpperCase(Locale.ROOT);
            String size = draft.size < 0 ? "" : " · " + android.text.format.Formatter.formatFileSize(this, draft.size);
            details.addView(label(input + size, 13, SECONDARY, false));
            row.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> {
                int index = session.drafts.indexOf(draft);
                if (index >= 0) session.currentIndex = index;
                listDialog.dismiss();
                refresh();
            });
            Button edit = button("Edit", false);
            edit.setPadding(dp(8), 0, dp(8), 0);
            edit.setOnClickListener(v -> {
                int index = session.drafts.indexOf(draft);
                if (index >= 0) session.currentIndex = index;
                listDialog.dismiss();
                refresh();
                editDraft(draft);
            });
            row.addView(edit, new LinearLayout.LayoutParams(dp(66), dp(48)));
            Button remove = button("×", false);
            remove.setTextSize(22);
            remove.setContentDescription("Remove " + name);
            remove.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Remove book?")
                .setMessage(name)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (dialog, which) -> {
                    removeFromQueue(draft);
                    listDialog.dismiss();
                    refresh();
                    if (!session.drafts.isEmpty()) showLoadedBooks();
                }).show());
            row.addView(remove, new LinearLayout.LayoutParams(dp(48), dp(48)));
            LinearLayout.LayoutParams rowSpace = new LinearLayout.LayoutParams(-1, -2);
            rowSpace.topMargin = dp(10);
            rows.addView(row, rowSpace);
        }
        scroll.addView(rows);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        Button close = button("Close", false);
        close.setOnClickListener(v -> listDialog.dismiss());
        LinearLayout.LayoutParams closeSpace = new LinearLayout.LayoutParams(-1, dp(44));
        closeSpace.topMargin = dp(10);
        content.addView(close, closeSpace);
        listDialog.setContentView(content);
        listDialog.show();
        android.view.Window window = listDialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(-1, (int)(getResources().getDisplayMetrics().heightPixels * 0.78));
        }
    }

    private LinearLayout screenTabs() {
        LinearLayout tabs = horizontal();
        tabs.setBackground(shape(CARD, 12, OUTLINE));
        convertTab = button("Convert", false);
        historyTab = button("History", false);
        convertTab.setOnClickListener(v -> closeHistory());
        historyTab.setOnClickListener(v -> showHistory());
        tabs.addView(convertTab, new LinearLayout.LayoutParams(0, dp(46), 1));
        tabs.addView(historyTab, new LinearLayout.LayoutParams(0, dp(46), 1));
        selectTab(false);
        return tabs;
    }

    private void selectTab(boolean history) {
        convertTab.setSelected(!history);
        historyTab.setSelected(history);
        convertTab.setBackground(shape(history ? CARD : 0xff3a4a60, 12, 0));
        historyTab.setBackground(shape(history ? 0xff3a4a60 : CARD, 12, 0));
    }

    private long fileSize(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0) && cursor.getLong(0) >= 0)
                return cursor.getLong(0);
        } catch (RuntimeException ignored) { }
        try (android.content.res.AssetFileDescriptor info = getContentResolver().openAssetFileDescriptor(uri, "r")) {
            return info == null ? -1 : info.getLength();
        } catch (IOException | RuntimeException ignored) { return -1; }
    }

    private String summary(Draft draft) {
        String missing = "—";
        if (draft == null) {
            return "Author: —\nSize: —\nFormat: —\nContents entries: —";
        }
        String input = draft.name.substring(draft.name.lastIndexOf('.') + 1).toUpperCase(Locale.ROOT);
        Books.Info info = draft.info;
        String author = draft.author == null || draft.author.isEmpty() ? missing : draft.author;
        String size = draft.size < 0 ? missing
            : android.text.format.Formatter.formatFileSize(this, draft.size);
        String chapters = info == null ? missing : info.chapters > 0 ? Integer.toString(info.chapters) : "None listed";
        return "Author: " + author + "\nSize: " + size + "\nFormat: " + input
            + "\nContents entries: " + chapters;
    }

    private TextView section(String name) {
        TextView title = label(name, 14, SECONDARY, true);
        title.setPadding(dp(8), dp(14), 0, dp(4));
        return title;
    }

    private void editDraft(Draft draft) {
        Dialog sheet = new Dialog(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(10), dp(18), dp(18));
        content.setBackground(shape(CARD, 22, OUTLINE));
        View handle = new View(this);
        handle.setBackground(shape(SECONDARY, 2, 0));
        LinearLayout.LayoutParams grip = new LinearLayout.LayoutParams(dp(36), dp(4));
        grip.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        content.addView(handle, grip);
        content.addView(section("BOOK OPTIONS"));
        content.addView(label("Edit book", 24, INK, true));
        EditText title = field(content, "Title", draft.title);
        EditText author = field(content, "Author", draft.author);
        content.addView(section("Output format"));
        Spinner output = new Spinner(this);
        ArrayAdapter<String> choices = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, FORMAT_LABELS);
        output.setAdapter(choices);
        output.setSelection(Math.max(0, java.util.Arrays.asList(FORMATS).indexOf(draft.extension)));
        content.addView(output, new LinearLayout.LayoutParams(-1, dp(48)));
        CheckBox detect = option(content, "Detect chapters when no contents are listed", draft.detect);
        CheckBox repair = option(content, "Fix contents layout", draft.repair);
        CheckBox dash = option(content, "Add a dash before chapter names", draft.dash);
        TextView example = label("Example: Chapter 1 → — Chapter 1", 13, SECONDARY, false);
        example.setPadding(dp(12), 0, 0, dp(10));
        content.addView(example);
        final boolean inQueue = session.drafts.contains(draft);
        final String originalExtension = draft.extension;
        final boolean originalDetect = draft.detect, originalRepair = draft.repair, originalDash = draft.dash;
        Runnable apply = () -> {
            draft.title = title.getText().toString().trim();
            draft.author = author.getText().toString().trim();
            draft.extension = FORMATS[output.getSelectedItemPosition()];
            draft.detect = detect.isChecked();
            draft.repair = repair.isChecked();
            draft.dash = dash.isChecked();
            if (!draft.extension.equals(originalExtension) || draft.detect != originalDetect
                    || draft.repair != originalRepair || draft.dash != originalDash)
                draft.customized = true;
        };
        if (inQueue) {
            Button saveChanges = button("Save", true);
            saveChanges.setOnClickListener(v -> {
                apply.run();
                sheet.dismiss();
                if (draft.folder != null) {
                    run("Saving changes…", () -> {
                        writeTextFile(new File(draft.folder, "job.json"), draft.json().toString());
                        return "Changes saved.";
                    });
                } else {
                    session.message = "Book updated.";
                    refresh();
                }
            });
            content.addView(saveChanges, new LinearLayout.LayoutParams(-1, dp(48)));
        } else {
            Button now = button("Convert now", true);
            now.setOnClickListener(v -> {
                apply.run();
                sheet.dismiss();
                closeHistory();
                convertDraft(draft);
            });
            content.addView(now, new LinearLayout.LayoutParams(-1, dp(48)));
            Button later = button("Save for later", false);
            later.setOnClickListener(v -> {
                apply.run();
                sheet.dismiss();
                closeHistory();
                run("Saving for later…", () -> saveDraft(draft));
            });
            LinearLayout.LayoutParams laterSpace = new LinearLayout.LayoutParams(-1, dp(48));
            laterSpace.topMargin = dp(2);
            content.addView(later, laterSpace);
        }
        Button cancel = button("Cancel", false);
        cancel.setFocusableInTouchMode(true);
        cancel.setOnClickListener(v -> sheet.dismiss());
        LinearLayout.LayoutParams cancelSpace = new LinearLayout.LayoutParams(-1, dp(48));
        cancelSpace.topMargin = dp(2);
        content.addView(cancel, cancelSpace);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        sheet.setContentView(scroll);
        cancel.requestFocus();
        sheet.show();
        android.view.Window window = sheet.getWindow();
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
            | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setGravity(android.view.Gravity.BOTTOM);
        window.setLayout(-1, -2);
    }

    private EditText field(LinearLayout content, String hint, String value) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(hint);
        input.setText(value);
        input.setTextColor(INK);
        input.setHintTextColor(SECONDARY);
        content.addView(input);
        return input;
    }

    private CheckBox option(LinearLayout content, String text, boolean checked) {
        CheckBox box = new CheckBox(this);
        box.setText(text);
        box.setTextColor(INK);
        box.setChecked(checked);
        content.addView(box);
        return box;
    }

    private void showSaveLaterChoice() {
        if (session.busy || session.drafts.isEmpty()) return;
        final java.util.ArrayList<Draft> books = new java.util.ArrayList<>(session.drafts);
        if (books.size() == 1) {
            run("Saving for later…", () -> saveDraft(books.get(0)));
            return;
        }
        showChoiceSheet("SAVE FOR LATER", "Save for later",
            books.size() + " books in queue",
            "Save as batch", () -> run("Saving batch for later…", () -> saveBatch(books)),
            "Save as separate books", () -> run("Saving books for later…", () -> saveDraftsSeparately(books)));
    }

    private String saveDraftsSeparately(java.util.List<Draft> books) throws Exception {
        for (Draft draft : books) saveDraft(draft);
        return books.size() == 1 ? "Saved 1 book for later. Open History to continue."
            : books.size() + " books saved separately. Open History to continue.";
    }

    private String saveBatch(java.util.List<Draft> books) throws Exception {
        File batchFolder = new File(queue, java.util.UUID.randomUUID().toString());
        if (!batchFolder.mkdirs()) throw new IOException("Could not create a saved batch.");
        java.util.ArrayList<File> oldFolders = new java.util.ArrayList<>();
        try {
            for (int i = 0; i < books.size(); i++) {
                Draft draft = books.get(i);
                File itemFolder = new File(batchFolder, "book-" + i);
                if (!itemFolder.mkdirs()) throw new IOException("Could not create a saved batch item.");
                oldFolders.add(draft.folder);
                writeDraft(draft, itemFolder, true);
            }
            writeTextFile(new File(batchFolder, "batch.json"),
                "{\"added\":" + System.currentTimeMillis() + "}");
            for (File old : oldFolders) {
                if (old == null) continue;
                File parent = old.getParentFile();
                if (parent == null) continue;
                if (parent.equals(queue) || isBatchFolder(parent)) {
                    removeDraft(old);
                    if (isBatchFolder(parent)) cleanupEmptyBatch(parent);
                }
            }
            return "Saved batch of " + books.size() + " books for later. Open History to continue.";
        } catch (Exception failure) {
            for (int i = 0; i < oldFolders.size() && i < books.size(); i++)
                books.get(i).folder = oldFolders.get(i);
            deleteBatchFolder(batchFolder);
            throw failure;
        }
    }

    private String saveDraft(Draft draft) throws Exception {
        File oldFolder = draft.folder;
        boolean inBatch = oldFolder != null && isBatchFolder(oldFolder.getParentFile());
        boolean fresh = oldFolder == null || inBatch;
        File folder = fresh ? new File(queue, java.util.UUID.randomUUID().toString()) : oldFolder;
        if (fresh && !folder.mkdirs()) throw new IOException("Could not create a saved job.");
        try {
            writeDraft(draft, folder, fresh);
            if (inBatch) {
                File parent = oldFolder.getParentFile();
                removeDraft(oldFolder);
                cleanupEmptyBatch(parent);
            }
            return "Saved for later. Open History to continue.";
        } catch (Exception failure) {
            if (fresh) {
                removeDraft(folder);
                draft.folder = oldFolder;
            }
            throw failure;
        }
    }

    private void writeDraft(Draft draft, File folder, boolean copySource) throws Exception {
        File oldFolder = draft.folder;
        try {
            if (copySource) {
                try (InputStream in = (oldFolder == null ? draft.open(getContentResolver())
                        : new FileInputStream(new File(oldFolder, "book")));
                     OutputStream out = new FileOutputStream(new File(folder, "book"))) {
                    byte[] buffer = new byte[8192];
                    long total = 0;
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        total += count;
                        if (total > Books.LIMIT) throw new IOException("This book exceeds the size limit.");
                        out.write(buffer, 0, count);
                    }
                }
            }
            writeTextFile(new File(folder, "job.json"), draft.json().toString());
            draft.folder = folder;
        } catch (Exception failure) {
            draft.folder = oldFolder;
            throw failure;
        }
    }

    private void writeTextFile(File file, String text) throws Exception {
        android.util.AtomicFile metadata = new android.util.AtomicFile(file);
        FileOutputStream output = metadata.startWrite();
        try {
            output.write(Books.utf(text));
            metadata.finishWrite(output);
        } catch (IOException failure) {
            metadata.failWrite(output);
            throw failure;
        }
    }

    private boolean removeDraft(File folder) {
        File metadata = new File(folder, "job.json");
        if (metadata.exists() && !metadata.delete()) return false;
        new File(folder, "book").delete();
        folder.delete();
        return true;
    }

    private boolean isBatchFolder(File folder) {
        return folder != null && folder.isDirectory() && new File(folder, "batch.json").isFile();
    }

    private java.util.List<File> batchItems(File batch) {
        java.util.List<File> result = new java.util.ArrayList<>();
        File[] children = batch == null ? null : batch.listFiles(File::isDirectory);
        if (children != null) {
            java.util.Arrays.sort(children, java.util.Comparator.comparing(File::getName));
            for (File child : children)
                if (new File(child, "job.json").isFile() && new File(child, "book").isFile()) result.add(child);
        }
        return result;
    }

    private void cleanupEmptyBatch(File parent) {
        if (!isBatchFolder(parent) || !batchItems(parent).isEmpty()) return;
        new File(parent, "batch.json").delete();
        parent.delete();
    }

    private boolean deleteBatchFolder(File batch) {
        boolean ok = true;
        for (File item : batchItems(batch)) ok &= removeDraft(item);
        new File(batch, "batch.json").delete();
        batch.delete();
        return ok && !batch.exists();
    }

    private void detachDraftsUnder(File target) {
        String prefix = target.getAbsolutePath() + File.separator;
        for (Draft draft : new java.util.ArrayList<>(session.drafts)) {
            if (draft.folder == null) continue;
            String path = draft.folder.getAbsolutePath();
            if (draft.folder.equals(target) || path.startsWith(prefix)) removeFromQueue(draft);
        }
    }

    private void addQueuedRow(LinearLayout list, File folder) {
        try {
            Draft draft = Draft.read(folder);
            LinearLayout row = horizontal();
            row.setBackground(shape(0xff26394e, 12, OUTLINE));
            row.setPadding(dp(10), dp(3), 0, dp(3));
            String name = draft.title.isEmpty() ? displayTitle(draft.name) : draft.title;
            TextView title = label(name + "\nPending · " + draft.extension.substring(1).toUpperCase(Locale.ROOT), 14, INK, true);
            title.setOnClickListener(v -> editDraft(draft));
            row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            if (selecting) {
                row.addView(selectionBox(folder));
                title.setOnClickListener(v -> toggleSelection(folder));
            } else {
                row.addView(iconButton(R.drawable.ic_repeat, "Convert saved book", () -> {
                    closeHistory();
                    editDraft(draft);
                }), actionSize());
                row.addView(iconButton(R.drawable.ic_delete, "Delete saved job", () -> {
                    new AlertDialog.Builder(this).setTitle("Delete saved job?")
                        .setMessage(name).setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete", (dialog, button) -> {
                            if (removeDraft(folder)) {
                                detachDraftsUnder(folder);
                            } else session.message = "Could not delete the saved job.";
                            refresh();
                            showHistory();
                        }).show();
                }), actionSize());
            }
            LinearLayout.LayoutParams item = new LinearLayout.LayoutParams(-1, -2);
            item.topMargin = dp(8);
            list.addView(row, item);
        } catch (Exception error) {
            list.addView(label("A saved job could not be opened.", 14, SECONDARY, false));
        }
    }

    private void addBatchRow(LinearLayout list, File batch) {
        java.util.List<File> items = batchItems(batch);
        if (items.isEmpty()) return;
        java.util.List<String> names = new java.util.ArrayList<>();
        for (File item : items) {
            try {
                Draft draft = Draft.read(item);
                names.add(draft.title.isEmpty() ? displayTitle(draft.name) : draft.title);
            } catch (Exception ignored) { }
        }
        String joined = android.text.TextUtils.join(" · ", names);
        LinearLayout row = horizontal();
        row.setBackground(shape(0xff26394e, 12, OUTLINE));
        row.setPadding(dp(10), dp(3), 0, dp(3));
        TextView title = label("Batch · " + items.size() + " books\nPending · " + joined, 14, INK, true);
        title.setMaxLines(3);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (selecting) {
            row.addView(selectionBox(batch));
            title.setOnClickListener(v -> toggleSelection(batch));
        } else {
            row.setOnClickListener(v -> restoreSavedBatch(batch));
            row.addView(iconButton(R.drawable.ic_repeat, "Open saved batch in Convert",
                () -> restoreSavedBatch(batch)), actionSize());
            row.addView(iconButton(R.drawable.ic_delete, "Delete saved batch", () -> {
                new AlertDialog.Builder(this).setTitle("Delete saved batch?")
                    .setMessage(items.size() + " books:\n" + joined)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete", (dialog, button) -> {
                        if (deleteBatchFolder(batch)) {
                            detachDraftsUnder(batch);
                        } else session.message = "Could not delete the saved batch.";
                        refresh();
                        showHistory();
                    }).show();
            }), actionSize());
        }
        LinearLayout.LayoutParams item = new LinearLayout.LayoutParams(-1, -2);
        item.topMargin = dp(8);
        list.addView(row, item);
    }

    private void restoreSavedBatch(File batch) {
        if (session.busy) return;
        java.util.List<File> items = batchItems(batch);
        final java.util.ArrayList<Draft> loaded = new java.util.ArrayList<>();
        for (File item : items) {
            try {
                loaded.add(Draft.read(item));
            } catch (Exception ignored) { }
        }
        if (loaded.isEmpty()) {
            session.message = "This saved batch could not be opened.";
            refresh();
            showHistory();
            return;
        }
        boolean same = session.drafts.size() == loaded.size();
        if (same) {
            for (int i = 0; i < loaded.size(); i++) {
                File currentFolder = session.drafts.get(i).folder;
                File loadedFolder = loaded.get(i).folder;
                if (currentFolder == null || loadedFolder == null
                        || !currentFolder.getAbsolutePath().equals(loadedFolder.getAbsolutePath())) {
                    same = false;
                    break;
                }
            }
        }
        if (same) {
            closeHistory();
            refresh();
            return;
        }
        if (!session.drafts.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Replace current queue?")
                .setMessage("Loading this saved batch will replace "
                    + session.drafts.size() + (session.drafts.size() == 1 ? " book" : " books")
                    + " currently in Convert.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Load batch", (dialog, button) -> loadSavedBatch(loaded))
                .show();
            return;
        }
        loadSavedBatch(loaded);
    }

    private void loadSavedBatch(java.util.List<Draft> loaded) {
        session.drafts.clear();
        session.drafts.addAll(loaded);
        session.currentIndex = 0;
        session.result = null;
        session.message = loaded.size() + (loaded.size() == 1 ? " book loaded from saved batch."
            : " books loaded from saved batch.");
        closeHistory();
        refresh();
    }

    private void pickSaveDestination(File book) {
        if (book == null || !book.isFile()) return;
        saveSelection = book;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(BookServer.mime(book.getName()));
        intent.putExtra(Intent.EXTRA_TITLE, book.getName());
        startActivityForResult(intent, SAVE);
    }

    private boolean horizontalSwipe(MotionEvent event, float x, float y, int direction) {
        float dx = event.getX() - x;
        float dy = Math.abs(event.getY() - y);
        return dx * direction > 80 * getResources().getDisplayMetrics().density && Math.abs(dx) > 2 * dy;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            touchX = event.getX();
            touchY = event.getY();
        } else if (!session.busy && event.getActionMasked() == MotionEvent.ACTION_UP
                && horizontalSwipe(event, touchX, touchY, historyScreen == null ? -1 : 1)) {
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            if (historyScreen == null) showHistory();
            else closeHistory();
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private void closeHistory() {
        if (historyScreen == null) return;
        screens.removeView(historyScreen);
        historyScreen = null;
        converterScreen.setVisibility(View.VISIBLE);
        selectTab(false);
    }

    @Override public void onBackPressed() {
        if (historyScreen != null) closeHistory();
        else super.onBackPressed();
    }

    private void showHistory() {
        if (session.busy) return;
        int position = historyScreen == null ? 0 : historyScreen.getScrollY();
        if (historyScreen != null) screens.removeView(historyScreen);
        File[] books = BookServer.books(library);
        java.util.Arrays.sort(books, java.util.Comparator.comparingLong(File::lastModified).reversed());
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        File[] queueEntries = queue.listFiles(File::isDirectory);
        java.util.List<File> drafts = new java.util.ArrayList<>();
        java.util.List<File> batches = new java.util.ArrayList<>();
        if (queueEntries != null) {
            for (File folder : queueEntries) {
                if (isBatchFolder(folder)) batches.add(folder);
                else if (new File(folder, "job.json").isFile()) drafts.add(folder);
            }
        }
        java.util.Comparator<File> recentFirst = java.util.Comparator.comparingLong(File::lastModified).reversed();
        batches.sort(recentFirst);
        drafts.sort(recentFirst);
        java.util.List<File> available = new java.util.ArrayList<>(java.util.Arrays.asList(books));
        available.addAll(batches);
        available.addAll(drafts);
        selected.retainAll(available);
        if (!available.isEmpty()) addSelectionControls(list, available);
        if (!batches.isEmpty() || !drafts.isEmpty()) {
            list.addView(section("Saved for later"));
            for (File batch : batches) addBatchRow(list, batch);
            for (File folder : drafts) addQueuedRow(list, folder);
        }
        if (books.length == 0 && batches.isEmpty() && drafts.isEmpty()) {
            TextView empty = label("No books are stored in the app.", 15, SECONDARY, false);
            empty.setPadding(dp(8), dp(16), 0, 0);
            list.addView(empty);
        }
        java.text.DateFormat date = android.text.format.DateFormat.getMediumDateFormat(this);
        String previousGroup = "";
        for (File book : books) {
            java.util.Calendar today = java.util.Calendar.getInstance();
            java.util.Calendar day = java.util.Calendar.getInstance();
            day.setTimeInMillis(book.lastModified());
            String group = today.get(java.util.Calendar.YEAR) == day.get(java.util.Calendar.YEAR)
                && today.get(java.util.Calendar.DAY_OF_YEAR) == day.get(java.util.Calendar.DAY_OF_YEAR)
                ? "Today" : "Earlier";
            if (!group.equals(previousGroup)) {
                list.addView(section(group));
                previousGroup = group;
            }
            LinearLayout row = horizontal();
            row.setPadding(dp(10), dp(6), 0, dp(6));
            row.setBackground(shape(CARD, 12, OUTLINE));
            LinearLayout details = new LinearLayout(this);
            details.setOrientation(LinearLayout.VERTICAL);
            TextView name = label(displayTitle(book.getName()), 16, INK, true);
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            details.addView(name);
            String extension = book.getName().substring(book.getName().lastIndexOf('.') + 1).toUpperCase(Locale.ROOT);
            details.addView(label(extension + " · " + date.format(new java.util.Date(book.lastModified())), 13, SECONDARY, false));
            details.setContentDescription("File details: " + book.getName());
            details.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("File details").setMessage(book.getName()).setPositiveButton("Close", null).show());
            row.addView(details, new LinearLayout.LayoutParams(0, -2, 1));
            if (selecting) {
                row.addView(selectionBox(book));
                details.setOnClickListener(v -> toggleSelection(book));
            } else {
                row.addView(iconButton(R.drawable.ic_save, "Save", () -> {
                    closeHistory();
                    pickSaveDestination(book);
                }), actionSize());
                row.addView(iconButton(R.drawable.ic_repeat, "Convert again", () -> chooseHistoryFormat(book)), actionSize());
                row.addView(iconButton(R.drawable.ic_delete, "Delete", () -> confirmRemoval(book)), actionSize());
            }
            LinearLayout.LayoutParams item = new LinearLayout.LayoutParams(-1, -2);
            item.topMargin = dp(8);
            list.addView(row, item);
        }
        scroll.addView(list);
        historyScreen = scroll;
        converterScreen.setVisibility(View.GONE);
        screens.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        selectTab(true);
        if (position > 0) scroll.post(() -> scroll.scrollTo(0, position));
    }

    private void addSelectionControls(LinearLayout list, java.util.List<File> available) {
        LinearLayout row = horizontal();
        if (!selecting) {
            Button select = button("Select", false);
            select.setOnClickListener(v -> { selecting = true; showHistory(); });
            row.addView(select);
            Button selectAll = button("Select all", false);
            selectAll.setOnClickListener(v -> {
                selecting = true;
                selected.clear();
                selected.addAll(available);
                showHistory();
            });
            LinearLayout.LayoutParams selectAllSpace = new LinearLayout.LayoutParams(-2, dp(48));
            selectAllSpace.leftMargin = dp(8);
            row.addView(selectAll, selectAllSpace);
            LinearLayout.LayoutParams controlsSpace = new LinearLayout.LayoutParams(-1, -2);
            controlsSpace.bottomMargin = dp(12);
            list.addView(row, controlsSpace);
            return;
        }
        boolean all = selected.size() == available.size();
        Button selectAll = button(all ? "Deselect all" : "Select all", false);
        selectAll.setOnClickListener(v -> {
            selected.clear();
            if (!all) selected.addAll(available);
            showHistory();
        });
        row.addView(selectAll);
        TextView count = label(selected.size() + " selected", 14, SECONDARY, false);
        LinearLayout.LayoutParams countSpace = new LinearLayout.LayoutParams(0, -2, 1);
        countSpace.leftMargin = dp(8);
        countSpace.rightMargin = dp(8);
        row.addView(count, countSpace);
        Button done = button("Done", false);
        done.setOnClickListener(v -> { selecting = false; selected.clear(); showHistory(); });
        row.addView(done);
        list.addView(row);
        LinearLayout actions = horizontal();
        Button convert = button("Convert selected", true);
        Button delete = button("Delete selected", false);
        convert.setEnabled(!selected.isEmpty());
        delete.setEnabled(!selected.isEmpty());
        convert.setOnClickListener(v -> chooseBatchFormat(new java.util.ArrayList<>(selected)));
        delete.setOnClickListener(v -> confirmBatchDelete(new java.util.ArrayList<>(selected)));
        actions.addView(convert, new LinearLayout.LayoutParams(0, dp(48), 1));
        LinearLayout.LayoutParams deleteSpace = new LinearLayout.LayoutParams(0, dp(48), 1);
        deleteSpace.leftMargin = dp(8);
        actions.addView(delete, deleteSpace);
        LinearLayout.LayoutParams actionsSpace = new LinearLayout.LayoutParams(-1, -2);
        actionsSpace.topMargin = dp(12);
        actionsSpace.bottomMargin = dp(12);
        list.addView(actions, actionsSpace);
    }

    private CheckBox selectionBox(File book) {
        CheckBox box = new CheckBox(this);
        box.setMinWidth(dp(48));
        box.setMinHeight(dp(48));
        box.setContentDescription("Select " + book.getName());
        box.setChecked(selected.contains(book));
        box.setOnClickListener(v -> toggleSelection(book));
        return box;
    }

    private void toggleSelection(File book) {
        if (!selected.remove(book)) selected.add(book);
        showHistory();
    }

    private void chooseBatchFormat(java.util.List<File> books) {
        String[] formats = new String[FORMAT_LABELS.length + 1];
        formats[0] = "Use saved formats";
        System.arraycopy(FORMAT_LABELS, 0, formats, 1, FORMAT_LABELS.length);
        new AlertDialog.Builder(this).setTitle("Convert " + books.size() + " selected books")
            .setItems(formats, (dialog, index) -> {
                selecting = false;
                selected.clear();
                closeHistory();
                convertBatch(books, index == 0 ? null : FORMATS[index - 1]);
            })
            .setNegativeButton("Cancel", null).show();
    }

    private void convertBatch(java.util.List<File> books, String output) {
        final java.util.ArrayList<File> items = new java.util.ArrayList<>();
        for (File book : books) {
            if (book.isDirectory() && isBatchFolder(book)) items.addAll(batchItems(book));
            else items.add(book);
        }
        long forecast = 0;
        for (File book : items) {
            if (book.isDirectory()) {
                try {
                    Draft draft = Draft.read(book);
                    forecast += ConversionEstimate.initial(draft.size, extensionOf(draft.name),
                        output == null ? draft.extension : output);
                } catch (Exception missing) { forecast += 30000; }
            } else forecast += ConversionEstimate.initial(book.length(), extensionOf(book.getName()),
                output == null ? extensionOf(book.getName()) : output);
        }
        runConversion(items.size(), forecast, () -> {
            int ok = 0;
            String firstError = "";
            for (int i = 0; i < items.size(); i++) {
                File book = items.get(i);
                final int index = i;
                runOnUiThread(() -> session.done = index);
                try {
                    if (book.isDirectory()) {
                        Draft draft = Draft.read(book);
                        if (output != null) draft.extension = output;
                        exportDraft(draft);
                    } else {
                        String extension = output == null ? book.getName().substring(book.getName().lastIndexOf('.')) : output;
                        exportHistoryBook(book, extension);
                    }
                    ok++;
                } catch (Exception | LinkageError error) {
                    if (firstError.isEmpty()) firstError = error.getMessage() == null ? "Check the file and try again." : error.getMessage();
                }
                int processed = i + 1;
                runOnUiThread(() -> {
                    session.done = processed;
                    if (session.screen != null) session.screen.updateProgress();
                });
            }
            if (ok != items.size())
                throw new IOException(ok + " of " + items.size() + " books converted. " + firstError);
            return ok + " books added to History.";
        });
    }

    private void confirmBatchDelete(java.util.List<File> books) {
        new AlertDialog.Builder(this).setTitle("Delete " + books.size() + " selected items?")
            .setMessage("Completed books are removed from Wi-Fi sharing. Separately saved copies are kept.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete", (dialog, button) -> {
                int deleted = 0;
                for (File book : books) {
                    boolean removed;
                    if (book.isDirectory() && isBatchFolder(book)) {
                        removed = deleteBatchFolder(book);
                        if (removed) detachDraftsUnder(book);
                    } else if (book.isDirectory()) {
                        removed = removeDraft(book);
                        if (removed) detachDraftsUnder(book);
                    } else {
                        removed = deleteHistoryBook(book);
                    }
                    if (!removed) continue;
                    selected.remove(book);
                    if (book.equals(session.result)) session.result = null;
                    deleted++;
                }
                selecting = !selected.isEmpty();
                new AlertDialog.Builder(this).setMessage(deleted + " of " + books.size() + " items deleted.")
                    .setPositiveButton("Close", null).show();
                refresh();
                showHistory();
            }).show();
    }

    static String displayTitle(String filename) {
        String title = filename.replaceFirst("\\.[^.]+$", "")
            .replaceFirst("(?i)_clean(?: \\(\\d+\\))?$", "")
            .replaceFirst("-\\d{8,}$", "").replace('_', ' ').trim();
        return title.isEmpty() ? filename : title;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void applyBars(android.view.Window window) {
        window.setStatusBarColor(SURFACE);
        window.setNavigationBarColor(SURFACE);
        window.getDecorView().setSystemUiVisibility(0);
    }

    private LinearLayout horizontal() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        return row;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        return label;
    }

    private android.graphics.drawable.GradientDrawable shape(int fill, int radius, int border) {
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setColor(fill);
        background.setCornerRadius(dp(radius));
        if (border != 0) background.setStroke(dp(1), border);
        return background;
    }

    private Button button(String title, boolean primary) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setMinimumWidth(0);
        button.setPadding(dp(12), 0, dp(12), 0);
        styleButton(button, primary);
        return button;
    }

    private void styleButton(Button button, boolean primary) {
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled}, shape(0xff303741, 12, OUTLINE));
        states.addState(new int[]{}, shape(primary ? NAVY : 0x00000000, 12, OUTLINE));
        button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x26384660), states, shape(CARD, 12, 0)));
        button.setTextColor(new android.content.res.ColorStateList(
            new int[][]{{-android.R.attr.state_enabled}, {}},
            new int[]{SECONDARY, primary ? SURFACE : NAVY}));
    }

    private LinearLayout.LayoutParams actionSize() {
        return new LinearLayout.LayoutParams(dp(48), dp(48));
    }

    private ImageButton iconButton(int resource, String title, Runnable action) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(resource);
        button.setColorFilter(NAVY);
        button.setContentDescription(title);
        if (android.os.Build.VERSION.SDK_INT >= 26) button.setTooltipText(title);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x26384660), null, shape(CARD, 12, 0)));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private android.util.AtomicFile historyMetadata(File book) {
        return new android.util.AtomicFile(new File(book.getParentFile(), book.getName() + ".metadata.json"));
    }

    private final java.util.Map<String, HistoryDetails> historyDetails = new java.util.HashMap<>();

    private boolean loadHistoryMetadata(File book, Draft draft) {
        HistoryDetails details = historyDetails.get(book.getName());
        if (details == null || details.size != book.length()) {
            try (InputStream input = historyMetadata(book).openRead()) {
                details = HistoryDetails.decode(new String(Books.read(input, 32768),
                    java.nio.charset.StandardCharsets.UTF_8), book.length());
            } catch (Exception missing) {
                return false;
            }
        }
        if (details == null) return false;
        historyDetails.put(book.getName(), details);
        Books.Info info = new Books.Info();
        info.title = details.title;
        info.author = details.author;
        info.language = details.language;
        info.chapters = details.chapters;
        draft.title = info.title;
        draft.author = info.author;
        draft.info = info;
        return true;
    }

    private void saveHistoryMetadata(File book, Books.Info info, String title, String author, int chapters) throws IOException {
        android.util.AtomicFile metadata = historyMetadata(book);
        FileOutputStream output = null;
        HistoryDetails details = new HistoryDetails(title == null ? displayTitle(book.getName()) : title,
            author, info == null ? "" : info.language, chapters, book.length());
        try {
            byte[] bytes = Books.utf(details.encode());
            output = metadata.startWrite();
            output.write(bytes);
            metadata.finishWrite(output);
            output = null;
            // Verify persistence before reporting conversion as complete.
            try (InputStream input = metadata.openRead()) {
                HistoryDetails restored = HistoryDetails.decode(new String(Books.read(input, 32768),
                    java.nio.charset.StandardCharsets.UTF_8), book.length());
                if (restored == null || !restored.title.equals(details.title)
                        || !restored.author.equals(details.author) || restored.chapters != details.chapters)
                    throw new IOException("Saved book details could not be verified.");
            }
            historyDetails.put(book.getName(), details);
        } catch (Exception failure) {
            if (output != null) metadata.failWrite(output);
            throw new IOException("Could not save converted book details.", failure);
        }
    }

    private Draft saveConvertedBook(File book, File preparedEpub) throws Exception {
        Draft details = new Draft();
        details.uri = Uri.fromFile(book);
        details.name = book.getName();
        details.extension = extensionOf(details.name);
        details.size = book.length();
        if (details.extension.equals(".epub") || details.extension.equals(".fb2")) {
            try (InputStream input = new FileInputStream(book)) {
                details.info = Books.inspect(input, details.name);
            }
        } else {
            try (InputStream input = new FileInputStream(preparedEpub)) {
                details.info = Books.inspect(input, "book.epub");
            }
            // Actual title, author and language come from the output header.
            // Chapter targets are those used to generate this output.
            KindleExport.readOutputMetadata(this, book, details.info);
        }
        details.title = fallbackTitle(details, details.info.title);
        details.author = details.info.author;
        saveHistoryMetadata(book, details.info, details.title, details.author, details.info.chapters);
        cachePreparedBook(book, preparedEpub);
        return details;
    }

    private boolean deleteHistoryBook(File book) {
        if (book.exists() && !book.delete()) return false;
        historyMetadata(book).delete();
        historyDetails.remove(book.getName());
        preparedHistoryBook(book).delete();
        return true;
    }

    private void chooseHistoryFormat(File book) {
        if (session.busy) return;
        Draft draft = new Draft();
        draft.uri = Uri.fromFile(book);
        draft.name = book.getName();
        draft.size = book.length();
        draft.extension = extensionOf(book.getName());
        draft.title = displayTitle(book.getName());
        closeHistory();
        // Opening the editor never parses or converts the book.
        // Legacy files without a record can still be edited by filename.
        if (!loadHistoryMetadata(book, draft)) {
            draft.author = "";
        }
        editDraft(draft);
    }

    private void convertFromHistory(File book, String extension) {
        runConversion(1, ConversionEstimate.initial(book.length(), extensionOf(book.getName()), extension), () -> exportHistoryBook(book, extension));
    }

    private String exportHistoryBook(File book, String extension) throws Exception {
        enginePhase(0, 0.3);
        String name = book.getName();
        File export = File.createTempFile("reconverted-", extension, getCacheDir());
        File normalized = readPreparedBook(book);
        try {
            File epub = normalized;
            if (epub == null) {
                if (name.endsWith(".epub")) epub = book;
                else {
                    normalized = File.createTempFile("reconvert-input-", ".epub", getCacheDir());
                    KindleExport.toEpub(this, book, normalized);
                    epub = normalized;
                }
            }
            enginePhase(0.3, 0.65);
            if (".epub".equals(extension)) {
                try (InputStream in = new FileInputStream(epub); OutputStream out = new FileOutputStream(export)) {
                    copyBook(in, out);
                }
            } else exportBook(epub, export, extension);
            enginePhase(0.95, 0.05);
            session.result = store(export, name.substring(0, name.lastIndexOf('.')), extension);
            try {
                saveConvertedBook(session.result, epub);
            } catch (Exception failure) {
                deleteHistoryBook(session.result);
                session.result = null;
                throw failure;
            }
            return extension.substring(1).toUpperCase(Locale.ROOT) + " ready. Added to conversion history.";
        } finally {
            export.delete();
            if (normalized != null) normalized.delete();
        }
    }

    private void exportBook(File epub, File result, String extension) throws Exception {
        if (".fb2".equals(extension)) KindleExport.toFb2(this, epub, result);
        else KindleExport.write(this, epub, result, ".mobi".equals(extension));
    }

    private void confirmRemoval(File book) {
        new AlertDialog.Builder(this)
            .setTitle("Delete shared copy?")
            .setMessage(book.getName() + "\n\nThis removes the book from history and Wi-Fi sharing. Copies saved separately are kept.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete", (dialog, button) -> {
                if (!deleteHistoryBook(book)) {
                    session.message = "Could not delete the book. Please try again.";
                } else {
                    if (book.equals(session.result)) session.result = null;
                    session.message = "Book removed from Wi-Fi sharing.";
                }
                refresh();
                showHistory();
            })
            .show();
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) return cursor.getString(0);
        } catch (RuntimeException ignored) { }
        return uri.getLastPathSegment();
    }

    private void prepareLibrary() throws IOException {
        if (!library.isDirectory() && !library.mkdirs()) throw new IOException("Could not open the book library.");
    }

    private File store(File temp, String name, String extension) throws IOException {
        String safe = name.replace('/', '_').replace('\\', '_').replaceAll("[\\p{Cntrl}]", "_");
        if (safe.length() > 64) safe = safe.substring(0, 64);
        if (safe.isEmpty()) safe = "Book";
        File destination = new File(library, safe + extension);
        for (int i = 2; destination.exists(); i++) destination = new File(library, safe + " (" + i + ")" + extension);
        if (!temp.renameTo(destination)) throw new IOException("Could not save the book in the library.");
        return destination;
    }

    private String importMobi(Uri uri, String name) throws Exception {
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".mobi"))
            throw new IOException("Choose a ready MOBI file.");
        prepareLibrary();
        File temp = File.createTempFile("imported-", ".part", library);
        try {
            try (InputStream source = getContentResolver().openInputStream(uri);
                 OutputStream output = new FileOutputStream(temp)) {
                if (source == null) throw new IOException("Could not open the selected file.");
                byte[] data = Books.read(source, Books.LIMIT);
                if (data.length < 78 || !"BOOKMOBI".equals(new String(data, 60, 8, java.nio.charset.StandardCharsets.US_ASCII)))
                    throw new IOException("This file is not a MOBI book.");
                output.write(data);
            }
            store(temp, name.substring(0, name.length() - 5), ".mobi");
            return "MOBI added to Wi-Fi sharing.";
        } finally {
            temp.delete();
        }
    }

    private void toggleServer() {
        if (session.server != null) {
            session.stopSharing();
        } else {
            try {
                Inet4Address address = (Inet4Address)wifiAddress();
                session.server = new BookServer(address, library);
            } catch (BindException error) {
                session.message = "Wi-Fi sharing could not start. Port 8080 is already in use.";
            } catch (IOException error) {
                session.message = error.getMessage();
            }
        }
        refresh();
    }

    private InetAddress wifiAddress() throws IOException {
        ConnectivityManager manager = getSystemService(ConnectivityManager.class);
        for (Network network : manager.getAllNetworks()) {
            NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
            LinkProperties properties = manager.getLinkProperties(network);
            if (properties == null) continue;
            for (LinkAddress link : properties.getLinkAddresses())
                if (link.getAddress() instanceof Inet4Address) return link.getAddress();
        }
        throw new IOException("Connect the phone to Wi-Fi, then try again.");
    }

    private interface Task { String execute() throws Exception; }

    private static String duration(long start) {
        long millis = android.os.SystemClock.elapsedRealtime() - start;
        if (millis < 1000) return String.format(Locale.ROOT, "%.1f s", millis / 1000.0);
        long seconds = millis / 1000;
        return seconds < 60 ? seconds + " s" : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private void enginePhase(double base, double span) {
        runOnUiThread(() -> {
            session.engineBase = base;
            session.engineSpan = span;
            session.fraction = Math.max(session.fraction, (session.done + base) / Math.max(1, session.total));
            if (session.screen != null) session.screen.updateProgress();
        });
    }

    private void engineProgress(double fraction) {
        runOnUiThread(() -> {
            double global = (session.done + session.engineBase + session.engineSpan
                * Math.max(0, Math.min(1, fraction))) / Math.max(1, session.total);
            session.fraction = Math.max(session.fraction, global);
            if (session.screen != null) session.screen.updateProgress();
        });
    }

    private void updateProgress() {
        progress.setVisibility(session.busy ? View.VISIBLE : View.GONE);
        progress.setIndeterminate(!session.conversion);
        if (session.conversion) {
            progress.setMax(1000);
            progress.setProgress((int)(1000 * Math.min(0.99, session.fraction)));
        }
        if (session.busy && session.conversion) {
            long spent = android.os.SystemClock.elapsedRealtime() - session.started;
            String remaining = ConversionEstimate.remaining(spent, session.expectedDuration, session.fraction);
            status.setText((session.total > 1 ? "Converting " + session.done + " / " + session.total
                : "Converting book…") + "  ·  " + duration(session.started) + "\n" + remaining);
        }
    }

    private void runConversion(int total, long forecast, Task task) {
        session.total = total;
        session.expectedDuration = forecast;
        run("Converting book…", task, true);
    }

    private void run(String message, Task task) {
        run(message, task, false);
    }

    private void run(String message, Task task, boolean conversion) {
        session.busy = true;
        session.conversion = conversion;
        session.started = android.os.SystemClock.elapsedRealtime();
        session.fraction = 0;
        session.engineBase = 0;
        session.engineSpan = 1;
        session.done = 0;
        session.resultBanner = null;
        session.message = message;
        refresh();
        new Thread(() -> {
            String result;
            boolean success;
            try {
                if (conversion) KindleExport.setProgress(new EngineProgress(this::engineProgress));
                result = task.execute();
                success = true;
            } catch (Exception error) {
                result = error.getMessage() == null ? "Check the book and try again." : error.getMessage();
                success = false;
            } catch (LinkageError error) {
                result = "The Kindle conversion engine could not start.";
                success = false;
            } catch (OutOfMemoryError error) {
                result = "This book is too large for the available memory.";
                success = false;
            }
            KindleExport.setProgress(null);
            String finalResult = result;
            boolean completed = success;
            String elapsed = duration(session.started);
            runOnUiThread(() -> {
                session.busy = false;
                session.message = conversion ? null : (completed ? "" : "Could not finish. ") + finalResult;
                if (conversion) {
                    if (completed) {
                        long spent = android.os.SystemClock.elapsedRealtime() - session.started;
                        getPreferences(MODE_PRIVATE).edit().putLong("last_conversion_per_book_ms",
                            spent / Math.max(1, session.total)).apply();
                    }
                    session.resultSuccess = completed;
                    session.resultBanner = (completed ? "Conversion complete" : "Conversion incomplete")
                        + "  ·  " + elapsed + "\n" + finalResult;
                }
                if (session.screen != null) session.screen.refresh();
            });
        }, "book-converter").start();
    }
}

