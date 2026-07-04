package ru.example.wifichannels;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiAvailableChannel;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int PERMISSION_REQUEST_CODE = 100;
    private static final int CREATE_CSV_REQUEST_CODE = 201;
    // Public WifiScanner band values accepted by WifiManager#getUsableChannels.
    private static final int WIFI_BAND_24_GHZ = 1;
    private static final int WIFI_BAND_5_GHZ_WITH_DFS = 6;
    private static final int WIFI_BAND_6_GHZ = 8;
    private static final int WIFI_BAND_60_GHZ = 16;
    private static final long AUTO_SCAN_INTERVAL_MS = 30_000;
    private static final int MAX_HISTORY_SAMPLES = 120;
    private static final int MAX_SNAPSHOTS = 10;
    private static final String SNAPSHOTS_FILE = "wifi_snapshots.tsv";
    static final int BAND_24_GHZ = 2400;
    static final int BAND_5_GHZ = 5000;
    static final int BAND_6_GHZ = 6000;
    static final int BAND_60_GHZ = 60000;

    private WifiManager wifiManager;
    private TextView statusView;
    private TextView recommendationView;
    private Button scanButton;
    private ChannelGraphView graphView;
    private Switch autoScanSwitch;
    private View networksPanel;
    private View graphPanel;
    private View connectionPanel;
    private View reportPanel;
    private Button networksTab;
    private Button graphTab;
    private Button connectionTab;
    private Button reportTab;
    private Button openRouterButton;
    private TextView connectionDetailsView;
    private TextView reportStatusView;
    private TextView reportOutputView;
    private NetworkListAdapter adapter;
    private final List<ScanResult> latestResults = new ArrayList<>();
    private final List<WifiSnapshot> snapshots = new ArrayList<>();
    private final Map<String, List<SignalSample>> signalHistory = new HashMap<>();
    private final Map<String, Long> lastHistoryTimestamps = new HashMap<>();
    private final Handler autoScanHandler = new Handler(Looper.getMainLooper());
    private int selectedBand = BAND_24_GHZ;
    private String pendingCsv;
    private ConnectionInfoReader.ConnectionData currentConnection;
    private String currentConnectionReport;
    private int sortMode;
    private int securityFilter;
    private int minimumSignal = -100;
    private boolean groupBySsid;
    private long lastUpdateTime;
    private boolean lastResultsWereFresh;
    private boolean receiverRegistered;

    private final Runnable autoScanRunnable = new Runnable() {
        @Override
        public void run() {
            if (!receiverRegistered || autoScanSwitch == null
                    || !autoScanSwitch.isChecked()) {
                return;
            }
            if (scanButton.isEnabled()) {
                requestScan();
            }
            autoScanHandler.postDelayed(this, AUTO_SCAN_INTERVAL_MS);
        }
    };

    private final BroadcastReceiver scanReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            boolean updated = intent.getBooleanExtra(
                    WifiManager.EXTRA_RESULTS_UPDATED, false);
            showResults(updated);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        applySystemBarInsets();

        wifiManager = (WifiManager) getApplicationContext()
                .getSystemService(Context.WIFI_SERVICE);
        statusView = findViewById(R.id.status);
        recommendationView = findViewById(R.id.recommendation);
        scanButton = findViewById(R.id.scan_button);
        graphView = findViewById(R.id.channel_graph);
        networksPanel = findViewById(R.id.networks_panel);
        graphPanel = findViewById(R.id.graph_panel);
        connectionPanel = findViewById(R.id.connection_panel);
        reportPanel = findViewById(R.id.report_panel);
        networksTab = findViewById(R.id.networks_tab);
        graphTab = findViewById(R.id.graph_tab);
        connectionTab = findViewById(R.id.connection_tab);
        reportTab = findViewById(R.id.report_tab);
        connectionDetailsView = findViewById(R.id.connection_details);
        openRouterButton = findViewById(R.id.open_router_button);
        reportStatusView = findViewById(R.id.report_status);
        reportOutputView = findViewById(R.id.report_output);
        Spinner bandSpinner = findViewById(R.id.band_spinner);
        Spinner sortSpinner = findViewById(R.id.sort_spinner);
        Spinner securitySpinner = findViewById(R.id.security_spinner);
        Spinner signalSpinner = findViewById(R.id.signal_spinner);
        autoScanSwitch = findViewById(R.id.auto_scan_switch);
        Switch groupSwitch = findViewById(R.id.group_switch);
        ListView networkList = findViewById(R.id.network_list);

        adapter = new NetworkListAdapter();
        networkList.setAdapter(adapter);
        networkList.setOnItemClickListener((parent, view, position, id) -> {
            NetworkRow row = adapter.getRow(position);
            if (row.members.size() > 1) {
                showNetworkGroup(row);
            } else {
                showNetworkDetails(row.result);
            }
        });
        scanButton.setOnClickListener(v -> requestScan());
        networksTab.setOnClickListener(v -> showTab(0));
        graphTab.setOnClickListener(v -> showTab(1));
        connectionTab.setOnClickListener(v -> showTab(2));
        reportTab.setOnClickListener(v -> showTab(3));
        findViewById(R.id.refresh_connection_button)
                .setOnClickListener(v -> updateConnectionPanel());
        openRouterButton.setOnClickListener(v -> openRouterPanel());
        findViewById(R.id.copy_connection_button)
                .setOnClickListener(v -> copyConnectionReport());
        findViewById(R.id.save_snapshot_button)
                .setOnClickListener(v -> saveCurrentSnapshot());
        findViewById(R.id.compare_button)
                .setOnClickListener(v -> compareLastSnapshots());
        findViewById(R.id.save_csv_button)
                .setOnClickListener(v -> requestCsvDestination());
        findViewById(R.id.share_csv_button)
                .setOnClickListener(v -> shareCurrentCsv());
        loadSnapshots();
        updateSnapshotStatus();
        showTab(0);
        autoScanSwitch.setOnCheckedChangeListener((button, checked) -> {
            autoScanHandler.removeCallbacks(autoScanRunnable);
            if (checked && receiverRegistered) {
                autoScanHandler.postDelayed(autoScanRunnable, AUTO_SCAN_INTERVAL_MS);
            }
        });
        groupSwitch.setOnCheckedChangeListener((button, checked) -> {
            groupBySsid = checked;
            renderIfReady();
        });

        ArrayAdapter<CharSequence> bandAdapter = ArrayAdapter.createFromResource(
                this, R.array.band_options, android.R.layout.simple_spinner_item);
        bandAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        bandSpinner.setAdapter(bandAdapter);
        bandSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(
                    AdapterView<?> parent, View view, int position, long id) {
                selectedBand = bandForPosition(position);
                if (lastUpdateTime != 0) {
                    renderResults();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                // Keep the previously selected band.
            }
        });

        configureSpinner(sortSpinner, R.array.sort_options);
        sortSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(
                    AdapterView<?> parent, View view, int position, long id) {
                sortMode = position;
                renderIfReady();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        configureSpinner(securitySpinner, R.array.security_filter_options);
        securitySpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(
                    AdapterView<?> parent, View view, int position, long id) {
                securityFilter = position;
                renderIfReady();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        configureSpinner(signalSpinner, R.array.signal_filter_options);
        signalSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(
                    AdapterView<?> parent, View view, int position, long id) {
                minimumSignal = signalThresholdForPosition(position);
                renderIfReady();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    private void showTab(int tab) {
        networksPanel.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        graphPanel.setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
        connectionPanel.setVisibility(tab == 2 ? View.VISIBLE : View.GONE);
        reportPanel.setVisibility(tab == 3 ? View.VISIBLE : View.GONE);
        networksTab.setSelected(tab == 0);
        graphTab.setSelected(tab == 1);
        connectionTab.setSelected(tab == 2);
        reportTab.setSelected(tab == 3);
        if (tab == 2) {
            updateConnectionPanel();
        }
    }

    private void updateConnectionPanel() {
        currentConnection = ConnectionInfoReader.read(this);
        String unavailable = getString(R.string.unknown_value);
        String frequency = currentConnection.frequency > 0
                ? currentConnection.frequency + " МГц" : unavailable;
        int channelNumber = currentConnection.frequency > 0
                ? frequencyToChannel(currentConnection.frequency) : -1;
        String channel = channelNumber > 0 ? String.valueOf(channelNumber) : unavailable;
        String band = currentConnection.frequency > 0
                ? bandName(currentConnection.frequency) : unavailable;
        String signal = currentConnection.rssi != Integer.MIN_VALUE
                ? currentConnection.rssi + " dBm" : unavailable;
        String standard = currentConnection.wifiStandard != 0
                ? wifiStandardName(currentConnection.wifiStandard) : unavailable;
        String security = currentConnection.securityType != -1
                ? securityTypeName(currentConnection.securityType) : unavailable;

        currentConnectionReport = getString(
                R.string.connection_details,
                currentConnection.connected
                        ? getString(R.string.connected_value)
                        : getString(R.string.not_connected_value),
                valueOrUnknown(currentConnection.ssid),
                valueOrUnknown(currentConnection.bssid),
                valueOrUnknown(currentConnection.ipAddresses),
                valueOrUnknown(currentConnection.gateway),
                valueOrUnknown(currentConnection.dnsServers),
                signal,
                frequency,
                channel,
                band,
                standard,
                security,
                speedOrUnknown(currentConnection.linkSpeedMbps),
                speedOrUnknown(currentConnection.rxSpeedMbps),
                speedOrUnknown(currentConnection.txSpeedMbps));
        connectionDetailsView.setText(currentConnectionReport);
        openRouterButton.setEnabled(
                currentConnection.gateway != null && !currentConnection.gateway.isEmpty());
    }

    private String valueOrUnknown(String value) {
        return value == null || value.isEmpty()
                ? getString(R.string.unknown_value) : value;
    }

    private String speedOrUnknown(int speed) {
        return speed >= 0
                ? getString(R.string.megabits_per_second, speed)
                : getString(R.string.unknown_value);
    }

    private void openRouterPanel() {
        if (currentConnection == null
                || currentConnection.gateway == null
                || currentConnection.gateway.isEmpty()) {
            Toast.makeText(this, R.string.gateway_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }
        String host = currentConnection.gateway.contains(":")
                ? "[" + currentConnection.gateway + "]" : currentConnection.gateway;
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("http://" + host));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            Toast.makeText(this, R.string.browser_unavailable, Toast.LENGTH_SHORT).show();
        }
    }

    private void copyConnectionReport() {
        if (currentConnectionReport == null) {
            updateConnectionPanel();
        }
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(
                    getString(R.string.connection_tab), currentConnectionReport));
            Toast.makeText(this, R.string.connection_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void configureSpinner(Spinner spinner, int optionsResource) {
        ArrayAdapter<CharSequence> spinnerAdapter = ArrayAdapter.createFromResource(
                this, optionsResource, android.R.layout.simple_spinner_item);
        spinnerAdapter.setDropDownViewResource(
                android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(spinnerAdapter);
    }

    private void renderIfReady() {
        if (lastUpdateTime != 0) {
            renderResults();
        }
    }

    private void applySystemBarInsets() {
        View root = findViewById(R.id.root);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            return;
        }
        int initialLeft = root.getPaddingLeft();
        int initialTop = root.getPaddingTop();
        int initialRight = root.getPaddingRight();
        int initialBottom = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((view, windowInsets) -> {
            android.graphics.Insets bars =
                    windowInsets.getInsets(WindowInsets.Type.systemBars());
            view.setPadding(
                    initialLeft + bars.left,
                    initialTop + bars.top,
                    initialRight + bars.right,
                    initialBottom + bars.bottom);
            return windowInsets;
        });
        root.requestApplyInsets();
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(scanReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(scanReceiver, filter);
        }
        receiverRegistered = true;

        if (hasRequiredPermissions()) {
            requestScan();
        } else {
            requestRequiredPermissions();
        }
        if (autoScanSwitch.isChecked()) {
            autoScanHandler.removeCallbacks(autoScanRunnable);
            autoScanHandler.postDelayed(autoScanRunnable, AUTO_SCAN_INTERVAL_MS);
        }
        updateConnectionPanel();
    }

    @Override
    protected void onStop() {
        autoScanHandler.removeCallbacks(autoScanRunnable);
        if (receiverRegistered) {
            unregisterReceiver(scanReceiver);
            receiverRegistered = false;
        }
        super.onStop();
    }

    private boolean hasRequiredPermissions() {
        boolean locationGranted = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            boolean nearbyGranted = checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES)
                    == PackageManager.PERMISSION_GRANTED;
            return locationGranted && nearbyGranted;
        }
        return locationGranted;
    }

    private void requestRequiredPermissions() {
        List<String> permissions = new ArrayList<>();
        permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.NEARBY_WIFI_DEVICES);
        }
        requestPermissions(permissions.toArray(new String[0]), PERMISSION_REQUEST_CODE);
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != PERMISSION_REQUEST_CODE) {
            return;
        }
        if (hasRequiredPermissions()) {
            requestScan();
        } else {
            statusView.setText(R.string.permission_required);
            Toast.makeText(this, R.string.permission_hint, Toast.LENGTH_LONG).show();
        }
    }

    private void requestScan() {
        if (!hasRequiredPermissions()) {
            requestRequiredPermissions();
            return;
        }
        if (!isLocationEnabled()) {
            statusView.setText(R.string.location_disabled);
            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
            return;
        }
        if (wifiManager == null || !wifiManager.isWifiEnabled()) {
            statusView.setText(R.string.wifi_disabled);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startActivity(new Intent(Settings.Panel.ACTION_WIFI));
            } else {
                startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
            }
            return;
        }

        scanButton.setEnabled(false);
        statusView.setText(R.string.scanning);
        boolean started;
        try {
            started = wifiManager.startScan();
        } catch (SecurityException error) {
            scanButton.setEnabled(true);
            statusView.setText(R.string.permission_required);
            return;
        }

        if (!started) {
            // Android can reject a new scan due to throttling; cached results remain useful.
            showResults(false);
        }
    }

    private boolean isLocationEnabled() {
        LocationManager manager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (manager == null) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return manager.isLocationEnabled();
        }
        return Settings.Secure.getInt(
                getContentResolver(),
                Settings.Secure.LOCATION_MODE,
                Settings.Secure.LOCATION_MODE_OFF) != Settings.Secure.LOCATION_MODE_OFF;
    }

    private void showResults(boolean freshResults) {
        scanButton.setEnabled(true);
        if (!hasRequiredPermissions()) {
            return;
        }

        List<ScanResult> results;
        try {
            results = new ArrayList<>(wifiManager.getScanResults());
        } catch (SecurityException error) {
            statusView.setText(R.string.permission_required);
            return;
        }

        Collections.sort(results, Comparator
                .comparingInt((ScanResult result) -> result.frequency)
                .thenComparing((ScanResult result) -> -result.level));

        recordSignalHistory(results);
        latestResults.clear();
        latestResults.addAll(results);
        lastResultsWereFresh = freshResults;
        lastUpdateTime = System.currentTimeMillis();
        renderResults();
    }

    private void recordSignalHistory(List<ScanResult> results) {
        long recordedAt = System.currentTimeMillis();
        for (ScanResult result : results) {
            if (!isUsableBssid(result.BSSID)) {
                continue;
            }
            String key = result.BSSID.toLowerCase(Locale.US);
            Long previousTimestamp = lastHistoryTimestamps.get(key);
            if (previousTimestamp != null && previousTimestamp == result.timestamp) {
                continue;
            }
            lastHistoryTimestamps.put(key, result.timestamp);
            List<SignalSample> samples = signalHistory.computeIfAbsent(
                    key, ignored -> new ArrayList<>());
            samples.add(new SignalSample(recordedAt, result.level));
            if (samples.size() > MAX_HISTORY_SAMPLES) {
                samples.remove(0);
            }
        }
    }

    private void renderResults() {
        List<ScanResult> bandResults = new ArrayList<>();
        for (ScanResult result : latestResults) {
            if (isFrequencyInBand(result.frequency, selectedBand)) {
                bandResults.add(result);
            }
        }

        List<ScanResult> results = new ArrayList<>();
        for (ScanResult result : bandResults) {
            boolean open = isOpenNetwork(result);
            boolean securityMatches = securityFilter == 0
                    || (securityFilter == 1 && open)
                    || (securityFilter == 2 && !open);
            if (securityMatches && result.level >= minimumSignal) {
                results.add(result);
            }
        }
        sortResults(results);

        String connectedBssid = connectedBssid();
        List<NetworkRow> rows = new ArrayList<>();
        Map<String, Integer> channelCounts = new LinkedHashMap<>();
        for (ScanResult result : bandResults) {
            int channel = frequencyToChannel(result.frequency);
            String band = bandName(result.frequency);
            String channelText = channel > 0 ? String.valueOf(channel) : "?";
            String key = band + " / " + channelText;
            channelCounts.put(key, channelCounts.getOrDefault(key, 0) + 1);
        }

        if (groupBySsid) {
            rows.addAll(buildGroupedRows(results, connectedBssid));
        } else {
            for (ScanResult result : results) {
                rows.add(buildSingleRow(result, connectedBssid));
            }
        }

        adapter.setRows(rows);

        graphView.setNetworks(bandResults, selectedBand);
        updateRecommendation(bandResults);

        String timestamp = DateFormat.getTimeInstance(DateFormat.MEDIUM)
                .format(new Date(lastUpdateTime));
        String source = lastResultsWereFresh
                ? getString(R.string.fresh_results) : getString(R.string.cached_results);
        String summary = buildChannelSummary(channelCounts);
        statusView.setText(getString(
                R.string.results_status,
                results.size(),
                bandResults.size(),
                bandDisplayName(selectedBand),
                timestamp,
                source,
                summary));
    }

    private NetworkRow buildSingleRow(ScanResult result, String connectedBssid) {
        int channel = frequencyToChannel(result.frequency);
        String band = bandName(result.frequency);
        String channelText = channel > 0 ? String.valueOf(channel) : "?";
        String ssid = displaySsid(result);
        int signalBars = WifiManager.calculateSignalLevel(result.level, 5);
        boolean connected = connectedBssid != null
                && connectedBssid.equalsIgnoreCase(result.BSSID);
        String rowText = (connected ? getString(R.string.connected_prefix) : "")
                + getString(
                R.string.network_row,
                ssid,
                result.BSSID,
                channelText,
                band,
                result.frequency,
                result.level,
                signalBars,
                securityName(result),
                channelWidthDisplay(result));
        return new NetworkRow(
                result, rowText, connected, Collections.singletonList(result));
    }

    private List<NetworkRow> buildGroupedRows(
            List<ScanResult> results, String connectedBssid) {
        Map<String, List<ScanResult>> groups = new LinkedHashMap<>();
        for (ScanResult result : results) {
            String key;
            if (result.SSID == null || result.SSID.isEmpty()) {
                key = "hidden:" + result.BSSID;
            } else {
                key = result.SSID.toLowerCase(Locale.US);
            }
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(result);
        }

        List<NetworkRow> rows = new ArrayList<>();
        for (List<ScanResult> members : groups.values()) {
            if (members.size() == 1) {
                rows.add(buildSingleRow(members.get(0), connectedBssid));
                continue;
            }
            ScanResult strongest = Collections.max(
                    members, Comparator.comparingInt((ScanResult result) -> result.level));
            boolean connected = false;
            Set<Integer> channels = new java.util.TreeSet<>();
            for (ScanResult member : members) {
                channels.add(frequencyToChannel(member.frequency));
                if (connectedBssid != null
                        && connectedBssid.equalsIgnoreCase(member.BSSID)) {
                    connected = true;
                }
            }
            String channelList = channels.toString()
                    .replace("[", "")
                    .replace("]", "");
            String rowText = (connected ? getString(R.string.connected_prefix) : "")
                    + getString(
                    R.string.group_network_row,
                    displaySsid(strongest),
                    members.size(),
                    strongest.level,
                    channelList,
                    securityName(strongest));
            rows.add(new NetworkRow(
                    strongest, rowText, connected, new ArrayList<>(members)));
        }
        return rows;
    }

    private String displaySsid(ScanResult result) {
        return result.SSID == null || result.SSID.isEmpty()
                ? getString(R.string.hidden_network) : result.SSID;
    }

    private void sortResults(List<ScanResult> results) {
        if (sortMode == 1) {
            results.sort(Comparator
                    .comparingInt((ScanResult result) -> result.frequency)
                    .thenComparingInt(result -> -result.level));
        } else if (sortMode == 2) {
            results.sort(Comparator
                    .comparing(
                            (ScanResult result) ->
                                    result.SSID == null ? "" : result.SSID,
                            String.CASE_INSENSITIVE_ORDER)
                    .thenComparingInt((ScanResult result) -> -result.level));
        } else {
            results.sort(Comparator
                    .comparingInt((ScanResult result) -> -result.level)
                    .thenComparingInt(result -> result.frequency));
        }
    }

    private static int signalThresholdForPosition(int position) {
        switch (position) {
            case 1:
                return -80;
            case 2:
                return -70;
            case 3:
                return -60;
            default:
                return -100;
        }
    }

    private void saveCurrentSnapshot() {
        if (latestResults.isEmpty()) {
            Toast.makeText(this, R.string.no_scan_to_save, Toast.LENGTH_SHORT).show();
            return;
        }
        WifiSnapshot snapshot = new WifiSnapshot(System.currentTimeMillis());
        for (ScanResult result : latestResults) {
            snapshot.entries.add(new SnapshotEntry(
                    result.SSID == null ? "" : result.SSID,
                    result.BSSID == null ? "" : result.BSSID,
                    result.frequency,
                    channelWidthDisplay(result),
                    result.level,
                    securityName(result)));
        }
        snapshots.add(snapshot);
        if (snapshots.size() > MAX_SNAPSHOTS) {
            snapshots.remove(0);
        }
        persistSnapshots();
        updateSnapshotStatus();
        reportOutputView.setText(getString(
                R.string.snapshot_saved_message,
                formatSnapshotTime(snapshot.timeMillis),
                snapshot.entries.size()));
    }

    private void compareLastSnapshots() {
        if (snapshots.size() < 2) {
            Toast.makeText(this, R.string.need_two_snapshots, Toast.LENGTH_SHORT).show();
            return;
        }
        WifiSnapshot older = snapshots.get(snapshots.size() - 2);
        WifiSnapshot newer = snapshots.get(snapshots.size() - 1);
        Map<String, SnapshotEntry> oldByBssid = entriesByBssid(older);
        Map<String, SnapshotEntry> newByBssid = entriesByBssid(newer);

        StringBuilder report = new StringBuilder(getString(
                R.string.comparison_header,
                formatSnapshotTime(older.timeMillis),
                formatSnapshotTime(newer.timeMillis)));
        int changes = 0;
        for (Map.Entry<String, SnapshotEntry> item : newByBssid.entrySet()) {
            if (!oldByBssid.containsKey(item.getKey())) {
                SnapshotEntry entry = item.getValue();
                report.append('\n').append(getString(
                        R.string.network_appeared,
                        snapshotDisplayName(entry),
                        frequencyToChannel(entry.frequency),
                        entry.level));
                changes++;
            }
        }
        for (Map.Entry<String, SnapshotEntry> item : oldByBssid.entrySet()) {
            if (!newByBssid.containsKey(item.getKey())) {
                report.append('\n').append(getString(
                        R.string.network_disappeared,
                        snapshotDisplayName(item.getValue())));
                changes++;
            }
        }
        for (Map.Entry<String, SnapshotEntry> item : newByBssid.entrySet()) {
            SnapshotEntry oldEntry = oldByBssid.get(item.getKey());
            SnapshotEntry newEntry = item.getValue();
            if (oldEntry == null) {
                continue;
            }
            if (oldEntry.frequency != newEntry.frequency) {
                report.append('\n').append(getString(
                        R.string.network_changed_channel,
                        snapshotDisplayName(newEntry),
                        frequencyToChannel(oldEntry.frequency),
                        frequencyToChannel(newEntry.frequency)));
                changes++;
            }
            int difference = newEntry.level - oldEntry.level;
            if (Math.abs(difference) >= 5) {
                report.append('\n').append(getString(
                        R.string.network_changed_signal,
                        snapshotDisplayName(newEntry),
                        oldEntry.level,
                        newEntry.level,
                        difference));
                changes++;
            }
        }
        if (changes == 0) {
            report.append('\n').append(getString(R.string.no_significant_changes));
        }
        reportOutputView.setText(report);
    }

    private static Map<String, SnapshotEntry> entriesByBssid(WifiSnapshot snapshot) {
        Map<String, SnapshotEntry> result = new LinkedHashMap<>();
        for (SnapshotEntry entry : snapshot.entries) {
            result.put(entry.bssid.toLowerCase(Locale.US), entry);
        }
        return result;
    }

    private String snapshotDisplayName(SnapshotEntry entry) {
        return entry.ssid.isEmpty() ? getString(R.string.hidden_network) : entry.ssid;
    }

    private void updateSnapshotStatus() {
        if (snapshots.isEmpty()) {
            reportStatusView.setText(R.string.no_snapshots);
            return;
        }
        WifiSnapshot latest = snapshots.get(snapshots.size() - 1);
        reportStatusView.setText(getString(
                R.string.snapshots_status,
                snapshots.size(),
                MAX_SNAPSHOTS,
                formatSnapshotTime(latest.timeMillis),
                latest.entries.size()));
    }

    private String formatSnapshotTime(long timeMillis) {
        return DateFormat.getDateTimeInstance(
                DateFormat.SHORT, DateFormat.MEDIUM).format(new Date(timeMillis));
    }

    private void persistSnapshots() {
        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                openFileOutput(SNAPSHOTS_FILE, Context.MODE_PRIVATE),
                StandardCharsets.UTF_8))) {
            for (WifiSnapshot snapshot : snapshots) {
                writer.write("S\t" + snapshot.timeMillis);
                writer.newLine();
                for (SnapshotEntry entry : snapshot.entries) {
                    writer.write("N\t"
                            + encodeField(entry.ssid) + "\t"
                            + encodeField(entry.bssid) + "\t"
                            + entry.frequency + "\t"
                            + encodeField(entry.width) + "\t"
                            + entry.level + "\t"
                            + encodeField(entry.security));
                    writer.newLine();
                }
            }
        } catch (IOException error) {
            Toast.makeText(this, R.string.snapshot_save_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void loadSnapshots() {
        snapshots.clear();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                openFileInput(SNAPSHOTS_FILE), StandardCharsets.UTF_8))) {
            WifiSnapshot current = null;
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split("\\t", -1);
                if (parts.length == 2 && parts[0].equals("S")) {
                    current = new WifiSnapshot(Long.parseLong(parts[1]));
                    snapshots.add(current);
                } else if (parts.length == 7 && parts[0].equals("N") && current != null) {
                    current.entries.add(new SnapshotEntry(
                            decodeField(parts[1]),
                            decodeField(parts[2]),
                            Integer.parseInt(parts[3]),
                            decodeField(parts[4]),
                            Integer.parseInt(parts[5]),
                            decodeField(parts[6])));
                }
            }
            while (snapshots.size() > MAX_SNAPSHOTS) {
                snapshots.remove(0);
            }
        } catch (IOException | IllegalArgumentException error) {
            snapshots.clear();
        }
    }

    private static String encodeField(String value) {
        return Base64.encodeToString(
                value.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static String decodeField(String value) {
        return new String(
                Base64.decode(value, Base64.NO_WRAP), StandardCharsets.UTF_8);
    }

    private void requestCsvDestination() {
        pendingCsv = buildCurrentCsv();
        if (pendingCsv == null) {
            Toast.makeText(this, R.string.no_scan_to_export, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/csv");
        intent.putExtra(Intent.EXTRA_TITLE, csvFileName());
        startActivityForResult(intent, CREATE_CSV_REQUEST_CODE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != CREATE_CSV_REQUEST_CODE
                || resultCode != RESULT_OK
                || data == null
                || data.getData() == null
                || pendingCsv == null) {
            return;
        }
        try (OutputStream stream =
                     getContentResolver().openOutputStream(data.getData())) {
            if (stream == null) {
                throw new IOException("No output stream");
            }
            stream.write(pendingCsv.getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, R.string.csv_saved, Toast.LENGTH_SHORT).show();
        } catch (IOException error) {
            Toast.makeText(this, R.string.csv_save_failed, Toast.LENGTH_LONG).show();
        } finally {
            pendingCsv = null;
        }
    }

    private void shareCurrentCsv() {
        String csv = buildCurrentCsv();
        if (csv == null) {
            Toast.makeText(this, R.string.no_scan_to_export, Toast.LENGTH_SHORT).show();
            return;
        }
        File directory = new File(getCacheDir(), "shared");
        if (!directory.exists() && !directory.mkdirs()) {
            Toast.makeText(this, R.string.csv_save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        File report = new File(directory, csvFileName());
        try (FileOutputStream stream = new FileOutputStream(report)) {
            stream.write(csv.getBytes(StandardCharsets.UTF_8));
        } catch (IOException error) {
            Toast.makeText(this, R.string.csv_save_failed, Toast.LENGTH_LONG).show();
            return;
        }

        Uri uri = new Uri.Builder()
                .scheme("content")
                .authority(getPackageName() + ".reports")
                .appendPath(report.getName())
                .build();
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/csv");
        share.putExtra(Intent.EXTRA_STREAM, uri);
        share.setClipData(ClipData.newRawUri("Wi‑Fi CSV", uri));
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, getString(R.string.share_csv)));
    }

    private String buildCurrentCsv() {
        if (latestResults.isEmpty()) {
            return null;
        }
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append("Время;SSID;BSSID;Диапазон;Канал;Частота МГц;Ширина МГц;RSSI dBm;Защита\n");
        String time = new SimpleDateFormat(
                "yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        for (ScanResult result : latestResults) {
            csv.append(csvField(time)).append(';')
                    .append(csvField(result.SSID == null ? "" : result.SSID)).append(';')
                    .append(csvField(result.BSSID == null ? "" : result.BSSID)).append(';')
                    .append(csvField(bandName(result.frequency))).append(';')
                    .append(frequencyToChannel(result.frequency)).append(';')
                    .append(result.frequency).append(';')
                    .append(csvField(channelWidthDisplay(result))).append(';')
                    .append(result.level).append(';')
                    .append(csvField(securityName(result))).append('\n');
        }
        return csv.toString();
    }

    private static String csvField(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static String csvFileName() {
        return "wifi-scan-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date())
                + ".csv";
    }

    private static boolean isOpenNetwork(ScanResult result) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            for (int type : result.getSecurityTypes()) {
                if (type == WifiInfo.SECURITY_TYPE_OPEN) {
                    return true;
                }
            }
            return false;
        }
        String capabilities = result.capabilities == null
                ? "" : result.capabilities.toUpperCase(Locale.US);
        return !capabilities.contains("WEP")
                && !capabilities.contains("WPA")
                && !capabilities.contains("SAE")
                && !capabilities.contains("EAP")
                && !capabilities.contains("OWE")
                && !capabilities.contains("PSK");
    }

    private String connectedBssid() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ConnectivityManager manager =
                        (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                Network activeNetwork = manager == null ? null : manager.getActiveNetwork();
                NetworkCapabilities capabilities = activeNetwork == null
                        ? null : manager.getNetworkCapabilities(activeNetwork);
                if (capabilities != null
                        && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        && capabilities.getTransportInfo() instanceof WifiInfo) {
                    String bssid = ((WifiInfo) capabilities.getTransportInfo()).getBSSID();
                    if (isUsableBssid(bssid)) {
                        return bssid;
                    }
                }
            }
            WifiInfo connection = wifiManager == null ? null : wifiManager.getConnectionInfo();
            String bssid = connection == null ? null : connection.getBSSID();
            return isUsableBssid(bssid) ? bssid : null;
        } catch (SecurityException error) {
            return null;
        }
    }

    private static boolean isUsableBssid(String bssid) {
        return bssid != null
                && !bssid.equals("02:00:00:00:00:00")
                && !bssid.equals("00:00:00:00:00:00");
    }

    private void showNetworkDetails(ScanResult result) {
        String ssid = result.SSID == null || result.SSID.isEmpty()
                ? getString(R.string.hidden_network) : result.SSID;
        int channel = frequencyToChannel(result.frequency);
        int centerFrequency = networkCenterFrequency(result);
        String currentBssid = connectedBssid();
        boolean connected = currentBssid != null
                && currentBssid.equalsIgnoreCase(result.BSSID);
        String details = getString(
                R.string.network_details,
                result.BSSID,
                connected
                        ? getString(R.string.connected_value)
                        : getString(R.string.not_connected_value),
                channel > 0 ? String.valueOf(channel) : "?",
                bandName(result.frequency),
                result.frequency,
                centerFrequency,
                channelWidthDisplay(result),
                result.level,
                securityName(result),
                wifiStandardName(result),
                lastSeenText(result),
                result.capabilities == null ? "—" : result.capabilities);

        new AlertDialog.Builder(this)
                .setTitle(ssid)
                .setMessage(details)
                .setPositiveButton(R.string.close, null)
                .setNegativeButton(
                        R.string.history,
                        (dialog, which) -> showSignalHistory(result))
                .setNeutralButton(R.string.copy, (dialog, which) -> {
                    ClipboardManager clipboard =
                            (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(
                                ClipData.newPlainText(ssid, ssid + "\n" + details));
                        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void showNetworkGroup(NetworkRow row) {
        List<ScanResult> members = new ArrayList<>(row.members);
        members.sort(Comparator.comparingInt((ScanResult result) -> -result.level));
        CharSequence[] items = new CharSequence[members.size()];
        for (int index = 0; index < members.size(); index++) {
            ScanResult member = members.get(index);
            items[index] = getString(
                    R.string.group_member,
                    member.BSSID,
                    frequencyToChannel(member.frequency),
                    member.level);
        }
        new AlertDialog.Builder(this)
                .setTitle(getString(
                        R.string.group_title, displaySsid(row.result), members.size()))
                .setItems(items, (dialog, which) -> showNetworkDetails(members.get(which)))
                .setNegativeButton(R.string.close, null)
                .show();
    }

    private void showSignalHistory(ScanResult result) {
        String key = result.BSSID == null ? "" : result.BSSID.toLowerCase(Locale.US);
        List<SignalSample> samples = signalHistory.get(key);
        if (samples == null || samples.isEmpty()) {
            Toast.makeText(this, R.string.history_empty, Toast.LENGTH_SHORT).show();
            return;
        }

        int minimum = Integer.MAX_VALUE;
        int maximum = Integer.MIN_VALUE;
        int total = 0;
        List<Integer> levels = new ArrayList<>();
        for (SignalSample sample : samples) {
            minimum = Math.min(minimum, sample.level);
            maximum = Math.max(maximum, sample.level);
            total += sample.level;
            levels.add(sample.level);
        }
        int average = Math.round(total / (float) samples.size());
        long durationSeconds = Math.max(
                0, (samples.get(samples.size() - 1).timeMillis
                        - samples.get(0).timeMillis) / 1000);

        SignalHistoryView historyView = new SignalHistoryView(this);
        historyView.setLevels(levels);
        historyView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (230 * getResources().getDisplayMetrics().density)));

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.history_title, displaySsid(result)))
                .setMessage(getString(
                        R.string.history_summary,
                        samples.size(),
                        minimum,
                        average,
                        maximum,
                        durationSeconds))
                .setView(historyView)
                .setPositiveButton(R.string.close, null)
                .show();
    }

    private String lastSeenText(ScanResult result) {
        if (result.timestamp <= 0) {
            return getString(R.string.unknown_value);
        }
        long ageSeconds = Math.max(
                0, (SystemClock.elapsedRealtime() * 1000 - result.timestamp) / 1_000_000);
        if (ageSeconds < 2) {
            return getString(R.string.just_now);
        }
        return getString(R.string.seconds_ago, ageSeconds);
    }

    private String wifiStandardName(ScanResult result) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return getString(R.string.unknown_value);
        }
        return wifiStandardName(result.getWifiStandard());
    }

    private String wifiStandardName(int standard) {
        if (standard == ScanResult.WIFI_STANDARD_LEGACY) {
            return "Legacy";
        }
        if (standard == ScanResult.WIFI_STANDARD_11N) {
            return "Wi‑Fi 4 (802.11n)";
        }
        if (standard == ScanResult.WIFI_STANDARD_11AC) {
            return "Wi‑Fi 5 (802.11ac)";
        }
        if (standard == ScanResult.WIFI_STANDARD_11AX) {
            return "Wi‑Fi 6/6E (802.11ax)";
        }
        if (standard == ScanResult.WIFI_STANDARD_11AD) {
            return "WiGig (802.11ad)";
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && standard == ScanResult.WIFI_STANDARD_11BE) {
            return "Wi‑Fi 7 (802.11be)";
        }
        return getString(R.string.unknown_value);
    }

    private String buildChannelSummary(Map<String, Integer> channelCounts) {
        if (channelCounts.isEmpty()) {
            return getString(R.string.no_networks);
        }
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : channelCounts.entrySet()) {
            parts.add(entry.getKey() + " (" + entry.getValue() + ")");
        }
        return String.join(", ", parts);
    }

    private void updateRecommendation(List<ScanResult> results) {
        if (results.isEmpty()) {
            recommendationView.setText(R.string.recommendation_unavailable);
            return;
        }

        ChannelAvailability availability = loadUsableChannels(selectedBand);
        List<Recommendation> recommendations =
                buildRecommendations(results, selectedBand, availability.channels);
        if (recommendations.isEmpty()) {
            recommendationView.setText(R.string.recommendation_unavailable);
            return;
        }

        StringBuilder text = new StringBuilder(getString(
                R.string.recommendations_title, bandDisplayName(selectedBand)));
        Set<Integer> shownChannels = new HashSet<>();
        int shown = 0;
        for (Recommendation recommendation : recommendations) {
            if (!shownChannels.add(recommendation.channel)) {
                continue;
            }
            shown++;
            text.append('\n').append(getString(
                    R.string.recommendation_option,
                    shown,
                    recommendation.channel,
                    recommendation.widthMhz,
                    recommendation.quality,
                    recommendation.dfs
                            ? getString(R.string.dfs_channel)
                            : getString(R.string.non_dfs_channel)));
            if (shown == 3) {
                break;
            }
        }
        text.append('\n').append(getString(
                availability.fromSystem
                        ? R.string.regulatory_channels_used
                        : R.string.regulatory_channels_unknown));
        recommendationView.setText(text);
    }

    private List<Recommendation> buildRecommendations(
            List<ScanResult> results, int band, Set<Integer> usableChannels) {
        List<Recommendation> options = new ArrayList<>();
        if (band == BAND_24_GHZ) {
            for (int channel : new int[]{1, 6, 11}) {
                addRecommendation(
                        options, results, usableChannels, band,
                        channel, channelToFrequency(channel, band), 20);
            }
        } else if (band == BAND_5_GHZ) {
            add5GhzBlocks(options, results, usableChannels, 160, new int[]{50, 114});
            add5GhzBlocks(
                    options, results, usableChannels, 80,
                    new int[]{42, 58, 106, 122, 138, 155, 171});
            add5GhzBlocks(
                    options, results, usableChannels, 40,
                    new int[]{38, 46, 54, 62, 102, 110, 118, 126, 134, 142,
                            151, 159, 167, 175});
            for (int channel : new int[]{
                    36, 40, 44, 48, 52, 56, 60, 64,
                    100, 104, 108, 112, 116, 120, 124, 128,
                    132, 136, 140, 144, 149, 153, 157, 161,
                    165, 169, 173, 177}) {
                addRecommendation(
                        options, results, usableChannels, band,
                        channel, channelToFrequency(channel, band), 20);
            }
        } else if (band == BAND_6_GHZ) {
            for (int widthMhz : new int[]{160, 80, 40, 20}) {
                int channelStep = widthMhz / 5;
                int lastPrimary = 233 - (channelStep - 4);
                for (int primary = 1; primary <= lastPrimary; primary += channelStep) {
                    int centerChannel = primary + widthMhz / 10 - 2;
                    addRecommendation(
                            options, results, usableChannels, band,
                            primary, channelToFrequency(centerChannel, band), widthMhz);
                }
            }
        } else {
            for (int channel = 1; channel <= 6; channel++) {
                addRecommendation(
                        options, results, usableChannels, band,
                        channel, channelToFrequency(channel, band), 2160);
            }
        }

        options.sort(Comparator
                .comparingDouble((Recommendation option) -> -option.rank)
                .thenComparingInt(option -> -option.quality)
                .thenComparingInt(option -> option.channel));
        return options;
    }

    private void add5GhzBlocks(
            List<Recommendation> options,
            List<ScanResult> results,
            Set<Integer> usableChannels,
            int widthMhz,
            int[] centerChannels) {
        for (int centerChannel : centerChannels) {
            int primaryChannel = centerChannel - widthMhz / 10 + 2;
            addRecommendation(
                    options, results, usableChannels, BAND_5_GHZ,
                    primaryChannel,
                    channelToFrequency(centerChannel, BAND_5_GHZ),
                    widthMhz);
        }
    }

    private void addRecommendation(
            List<Recommendation> options,
            List<ScanResult> results,
            Set<Integer> usableChannels,
            int band,
            int primaryChannel,
            int centerFrequency,
            int widthMhz) {
        if (!isOptionUsable(usableChannels, band, centerFrequency, widthMhz)) {
            return;
        }

        double penalty = 0;
        for (ScanResult result : results) {
            if (result.channelWidth == ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ) {
                int firstCenter = result.centerFreq0 > 0
                        ? result.centerFreq0 : networkCenterFrequency(result);
                penalty += overlapPenalty(
                        centerFrequency, widthMhz, firstCenter, 80, result.level);
                if (result.centerFreq1 > 0) {
                    penalty += overlapPenalty(
                            centerFrequency, widthMhz,
                            result.centerFreq1, 80, result.level);
                }
            } else {
                int networkWidth = band == BAND_60_GHZ
                        ? 2160 : channelWidthMhz(result);
                penalty += overlapPenalty(
                        centerFrequency,
                        widthMhz,
                        networkCenterFrequency(result),
                        networkWidth,
                        result.level);
            }
        }

        int quality = (int) Math.round(Math.max(
                0, 100 - 20 * Math.log10(1 + penalty)));
        boolean dfs = band == BAND_5_GHZ
                && optionUsesDfsChannels(centerFrequency, widthMhz);
        double bandwidthBonus = widthMhz <= 20
                ? 0 : Math.min(6, 2 * (Math.log(widthMhz / 20.0) / Math.log(2)));
        double rank = quality + bandwidthBonus - (dfs ? 4 : 0);
        options.add(new Recommendation(
                primaryChannel, widthMhz, quality, dfs, rank));
    }

    private static double overlapPenalty(
            int candidateCenter,
            int candidateWidth,
            int networkCenter,
            int networkWidth,
            int rssi) {
        double candidateLeft = candidateCenter - candidateWidth / 2.0;
        double candidateRight = candidateCenter + candidateWidth / 2.0;
        double networkLeft = networkCenter - networkWidth / 2.0;
        double networkRight = networkCenter + networkWidth / 2.0;
        double overlapMhz = Math.max(
                0, Math.min(candidateRight, networkRight)
                        - Math.max(candidateLeft, networkLeft));
        if (overlapMhz == 0) {
            return 0;
        }
        double signalWeight = Math.pow(10, (rssi + 100) / 20.0);
        return signalWeight * overlapMhz / candidateWidth;
    }

    private static boolean isOptionUsable(
            Set<Integer> usableChannels,
            int band,
            int centerFrequency,
            int widthMhz) {
        if (usableChannels.isEmpty()) {
            return true;
        }
        if (band == BAND_60_GHZ) {
            return usableChannels.contains(frequencyToChannel(centerFrequency));
        }
        int segments = Math.max(1, widthMhz / 20);
        int firstPrimaryFrequency = centerFrequency - widthMhz / 2 + 10;
        for (int segment = 0; segment < segments; segment++) {
            int frequency = firstPrimaryFrequency + segment * 20;
            if (!usableChannels.contains(frequencyToChannel(frequency))) {
                return false;
            }
        }
        return true;
    }

    private static boolean optionUsesDfsChannels(int centerFrequency, int widthMhz) {
        int segments = Math.max(1, widthMhz / 20);
        int firstPrimaryFrequency = centerFrequency - widthMhz / 2 + 10;
        for (int segment = 0; segment < segments; segment++) {
            int channel = frequencyToChannel(firstPrimaryFrequency + segment * 20);
            if (channel >= 52 && channel <= 144) {
                return true;
            }
        }
        return false;
    }

    private ChannelAvailability loadUsableChannels(int band) {
        Set<Integer> channels = new HashSet<>();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return new ChannelAvailability(channels, false);
        }
        int scannerBand;
        if (band == BAND_24_GHZ) {
            scannerBand = WIFI_BAND_24_GHZ;
        } else if (band == BAND_5_GHZ) {
            scannerBand = WIFI_BAND_5_GHZ_WITH_DFS;
        } else if (band == BAND_6_GHZ) {
            scannerBand = WIFI_BAND_6_GHZ;
        } else {
            scannerBand = WIFI_BAND_60_GHZ;
        }
        try {
            List<WifiAvailableChannel> available = wifiManager.getUsableChannels(
                    scannerBand, WifiAvailableChannel.OP_MODE_STA);
            for (WifiAvailableChannel channel : available) {
                int channelNumber = frequencyToChannel(channel.getFrequencyMhz());
                if (channelNumber > 0) {
                    channels.add(channelNumber);
                }
            }
            return new ChannelAvailability(channels, !channels.isEmpty());
        } catch (SecurityException | UnsupportedOperationException | IllegalArgumentException error) {
            return new ChannelAvailability(channels, false);
        }
    }

    static int channelToFrequency(int channel, int band) {
        if (band == BAND_24_GHZ) {
            return channel == 14 ? 2484 : 2407 + channel * 5;
        }
        if (band == BAND_5_GHZ) {
            return 5000 + channel * 5;
        }
        if (band == BAND_6_GHZ) {
            return 5950 + channel * 5;
        }
        return 56160 + channel * 2160;
    }

    static int networkCenterFrequency(ScanResult result) {
        if (result.channelWidth == ScanResult.CHANNEL_WIDTH_20MHZ) {
            return result.frequency;
        }

        int primaryChannel = frequencyToChannel(result.frequency);
        int centerChannel = primaryChannel;
        int widthMhz = result.channelWidth == ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ
                ? 80 : channelWidthMhz(result);

        if (isFrequencyInBand(result.frequency, BAND_5_GHZ)) {
            int[] validCenters = null;
            if (widthMhz == 40) {
                validCenters = new int[]{
                        38, 46, 54, 62, 102, 110, 118, 126, 134, 142,
                        151, 159, 167, 175
                };
            } else if (widthMhz == 80) {
                validCenters = new int[]{42, 58, 106, 122, 138, 155, 171};
            } else if (widthMhz == 160) {
                validCenters = new int[]{50, 114, 163};
            }

            if (validCenters != null) {
                int reportedCenter = result.centerFreq0 > 0
                        ? frequencyToChannel(result.centerFreq0) : -1;
                centerChannel = containsChannel(validCenters, reportedCenter)
                        ? reportedCenter : nearestChannel(primaryChannel, validCenters);
                return channelToFrequency(centerChannel, BAND_5_GHZ);
            }
            return result.centerFreq0 > 0 ? result.centerFreq0 : result.frequency;
        }

        if (isFrequencyInBand(result.frequency, BAND_6_GHZ)) {
            int channelStep = Math.max(4, widthMhz / 5);
            int firstCenter = channelStep / 2 - 1;
            int block = Math.round((primaryChannel - firstCenter) / (float) channelStep);
            centerChannel = firstCenter + Math.max(0, block) * channelStep;
            return channelToFrequency(centerChannel, BAND_6_GHZ);
        }
        return result.centerFreq0 > 0 ? result.centerFreq0 : result.frequency;
    }

    private static boolean containsChannel(int[] channels, int channel) {
        for (int candidate : channels) {
            if (candidate == channel) {
                return true;
            }
        }
        return false;
    }

    private static int nearestChannel(int channel, int[] centers) {
        int nearest = centers[0];
        int nearestDistance = Math.abs(channel - nearest);
        for (int center : centers) {
            int distance = Math.abs(channel - center);
            if (distance < nearestDistance) {
                nearest = center;
                nearestDistance = distance;
            }
        }
        return nearest;
    }

    private static String channelWidthDisplay(ScanResult result) {
        if (result.channelWidth == ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ) {
            return "80+80";
        }
        return String.valueOf(channelWidthMhz(result));
    }

    static int channelWidthMhz(ScanResult result) {
        switch (result.channelWidth) {
            case ScanResult.CHANNEL_WIDTH_40MHZ:
                return 40;
            case ScanResult.CHANNEL_WIDTH_80MHZ:
                return 80;
            case ScanResult.CHANNEL_WIDTH_160MHZ:
            case ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ:
                return 160;
            case ScanResult.CHANNEL_WIDTH_320MHZ:
                return 320;
            default:
                return 20;
        }
    }

    private static int bandForPosition(int position) {
        switch (position) {
            case 1:
                return BAND_5_GHZ;
            case 2:
                return BAND_6_GHZ;
            case 3:
                return BAND_60_GHZ;
            default:
                return BAND_24_GHZ;
        }
    }

    static boolean isFrequencyInBand(int frequencyMhz, int band) {
        if (band == BAND_24_GHZ) {
            return frequencyMhz >= 2400 && frequencyMhz < 2500;
        }
        if (band == BAND_5_GHZ) {
            return frequencyMhz >= 4900 && frequencyMhz < 5925;
        }
        if (band == BAND_6_GHZ) {
            return frequencyMhz >= 5925 && frequencyMhz < 7125;
        }
        return frequencyMhz >= 57000 && frequencyMhz < 71000;
    }

    private String bandDisplayName(int band) {
        if (band == BAND_24_GHZ) {
            return getString(R.string.band_24);
        }
        if (band == BAND_5_GHZ) {
            return getString(R.string.band_5);
        }
        if (band == BAND_6_GHZ) {
            return getString(R.string.band_6);
        }
        return getString(R.string.band_60);
    }

    static int frequencyToChannel(int frequencyMhz) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ScanResult.convertFrequencyMhzToChannelIfSupported(frequencyMhz);
        }
        if (frequencyMhz == 2484) {
            return 14;
        }
        if (frequencyMhz >= 2412 && frequencyMhz <= 2472) {
            return (frequencyMhz - 2407) / 5;
        }
        if (frequencyMhz >= 4910 && frequencyMhz < 5000) {
            return (frequencyMhz - 4000) / 5;
        }
        if (frequencyMhz >= 5000 && frequencyMhz <= 5895) {
            return (frequencyMhz - 5000) / 5;
        }
        if (frequencyMhz == 5935) {
            return 2;
        }
        if (frequencyMhz >= 5955 && frequencyMhz <= 7115) {
            return (frequencyMhz - 5950) / 5;
        }
        if (frequencyMhz >= 58320 && frequencyMhz <= 69120) {
            return (frequencyMhz - 56160) / 2160;
        }
        return -1;
    }

    private static String bandName(int frequencyMhz) {
        if (frequencyMhz >= 2400 && frequencyMhz < 2500) {
            return "2,4 ГГц";
        }
        if (frequencyMhz >= 4900 && frequencyMhz < 5925) {
            return "5 ГГц";
        }
        if (frequencyMhz >= 5925 && frequencyMhz < 7125) {
            return "6 ГГц";
        }
        if (frequencyMhz >= 57000 && frequencyMhz < 71000) {
            return "60 ГГц";
        }
        return frequencyMhz + " МГц";
    }

    private static String securityName(ScanResult result) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            int[] types = result.getSecurityTypes();
            List<String> names = new ArrayList<>();
            for (int type : types) {
                String name = securityTypeName(type);
                if (!names.contains(name)) {
                    names.add(name);
                }
            }
            return names.isEmpty() ? "Открытая" : String.join("/", names);
        }

        String capabilities = result.capabilities == null
                ? "" : result.capabilities.toUpperCase(Locale.US);
        if (capabilities.contains("WPA3") || capabilities.contains("SAE")) {
            return "WPA3";
        }
        if (capabilities.contains("WPA2")) {
            return "WPA2";
        }
        if (capabilities.contains("WPA")) {
            return "WPA";
        }
        if (capabilities.contains("WEP")) {
            return "WEP";
        }
        return "Открытая";
    }

    private static String securityTypeName(int type) {
        switch (type) {
            case WifiInfo.SECURITY_TYPE_OPEN:
                return "Открытая";
            case WifiInfo.SECURITY_TYPE_WEP:
                return "WEP";
            case WifiInfo.SECURITY_TYPE_PSK:
                return "WPA/WPA2";
            case WifiInfo.SECURITY_TYPE_EAP:
                return "Enterprise";
            case WifiInfo.SECURITY_TYPE_SAE:
                return "WPA3";
            case WifiInfo.SECURITY_TYPE_OWE:
                return "OWE";
            case WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE:
                return "WPA3 Enterprise";
            case WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT:
                return "WPA3 Enterprise 192";
            case WifiInfo.SECURITY_TYPE_PASSPOINT_R1_R2:
                return "Passpoint";
            case WifiInfo.SECURITY_TYPE_PASSPOINT_R3:
                return "Passpoint R3";
            default:
                return "Тип " + type;
        }
    }

    private final class NetworkListAdapter extends BaseAdapter {
        private final List<NetworkRow> rows = new ArrayList<>();

        void setRows(List<NetworkRow> newRows) {
            rows.clear();
            rows.addAll(newRows);
            notifyDataSetChanged();
        }

        NetworkRow getRow(int position) {
            return rows.get(position);
        }

        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public NetworkRow getItem(int position) {
            return rows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            TextView textView;
            if (convertView instanceof TextView) {
                textView = (TextView) convertView;
            } else {
                textView = (TextView) getLayoutInflater().inflate(
                        R.layout.item_network, parent, false);
            }
            NetworkRow row = rows.get(position);
            textView.setText(row.text);
            textView.setBackgroundResource(
                    row.connected
                            ? R.drawable.connected_network_background
                            : android.R.color.transparent);
            return textView;
        }
    }

    private static final class NetworkRow {
        final ScanResult result;
        final String text;
        final boolean connected;
        final List<ScanResult> members;

        NetworkRow(
                ScanResult result,
                String text,
                boolean connected,
                List<ScanResult> members) {
            this.result = result;
            this.text = text;
            this.connected = connected;
            this.members = members;
        }
    }

    private static final class SignalSample {
        final long timeMillis;
        final int level;

        SignalSample(long timeMillis, int level) {
            this.timeMillis = timeMillis;
            this.level = level;
        }
    }

    private static final class WifiSnapshot {
        final long timeMillis;
        final List<SnapshotEntry> entries = new ArrayList<>();

        WifiSnapshot(long timeMillis) {
            this.timeMillis = timeMillis;
        }
    }

    private static final class SnapshotEntry {
        final String ssid;
        final String bssid;
        final int frequency;
        final String width;
        final int level;
        final String security;

        SnapshotEntry(
                String ssid,
                String bssid,
                int frequency,
                String width,
                int level,
                String security) {
            this.ssid = ssid;
            this.bssid = bssid;
            this.frequency = frequency;
            this.width = width;
            this.level = level;
            this.security = security;
        }
    }

    private static final class Recommendation {
        final int channel;
        final int widthMhz;
        final int quality;
        final boolean dfs;
        final double rank;

        Recommendation(int channel, int widthMhz, int quality, boolean dfs, double rank) {
            this.channel = channel;
            this.widthMhz = widthMhz;
            this.quality = quality;
            this.dfs = dfs;
            this.rank = rank;
        }
    }

    private static final class ChannelAvailability {
        final Set<Integer> channels;
        final boolean fromSystem;

        ChannelAvailability(Set<Integer> channels, boolean fromSystem) {
            this.channels = channels;
            this.fromSystem = fromSystem;
        }
    }
}
