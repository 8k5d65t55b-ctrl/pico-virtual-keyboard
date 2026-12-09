package com.pico.keyboard;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {

    private BluetoothAdapter adapter;
    private BluetoothHidDevice hid;
    private BluetoothDevice host;
    private TextView status;

    private boolean ready = false;
    private boolean shift = false;
    private boolean ctrl = false;
    private boolean alt = false;
    private boolean caps = false;

    private final Map<String, Button> modifiers =
        new HashMap<>();

    private final byte[] descriptor = {
        0x05,0x01,0x09,0x06,(byte)0xA1,0x01,
        0x05,0x07,0x19,(byte)0xE0,0x29,(byte)0xE7,
        0x15,0x00,0x25,0x01,0x75,0x01,
        (byte)0x95,0x08,(byte)0x81,0x02,
        (byte)0x95,0x01,0x75,0x08,(byte)0x81,0x01,
        (byte)0x95,0x06,0x75,0x08,0x15,0x00,
        0x25,0x65,0x05,0x07,0x19,0x00,
        0x29,0x65,(byte)0x81,0x00,(byte)0xC0
    };

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);

        getWindow().addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        getWindow().getDecorView()
            .setSystemUiVisibility(5894);

        createKeyboard();

        adapter = BluetoothAdapter.getDefaultAdapter();

        if (adapter == null) {
            status.setText("Bluetooth tidak tersedia");
            return;
        }

        checkPermissions();
    }

    private boolean hasPermissions() {

        if (Build.VERSION.SDK_INT < 31)
            return true;

        return checkSelfPermission(
            Manifest.permission.BLUETOOTH_CONNECT)
            == PackageManager.PERMISSION_GRANTED

            && checkSelfPermission(
            Manifest.permission.BLUETOOTH_ADVERTISE)
            == PackageManager.PERMISSION_GRANTED;
    }

    private void checkPermissions() {

        if (!hasPermissions()) {

            requestPermissions(new String[]{
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE
            }, 10);

        } else {
            initBluetooth();
        }
    }

    @Override
    public void onRequestPermissionsResult(
        int request,
        String[] permissions,
        int[] results) {

        super.onRequestPermissionsResult(
            request, permissions, results);

        if (request == 10) {
            if (hasPermissions())
                initBluetooth();
            else
                status.setText("Izin Bluetooth diperlukan");
        }
    }

    private void initBluetooth() {

        if (adapter == null || !hasPermissions())
            return;

        if (hid != null)
            return;

        try {

            if (!adapter.isEnabled()) {

                startActivityForResult(
                    new Intent(
                        BluetoothAdapter.ACTION_REQUEST_ENABLE),
                    20);

                return;
            }

            boolean supported = adapter.getProfileProxy(
                this,
                new BluetoothProfile.ServiceListener() {

                    @Override
                    public void onServiceConnected(
                        int profile,
                        BluetoothProfile proxy) {

                        if (profile !=
                            BluetoothProfile.HID_DEVICE)
                            return;

                        hid = (BluetoothHidDevice) proxy;

                        registerKeyboard();
                    }

                    @Override
                    public void onServiceDisconnected(
                        int profile) {

                        hid = null;
                        host = null;
                        ready = false;

                        status.setText(
                            "Layanan Bluetooth terputus");
                    }

                },
                BluetoothProfile.HID_DEVICE);

            if (!supported)
                status.setText(
                    "Bluetooth HID tidak didukung");

        } catch (Exception e) {

            status.setText(
                "Bluetooth error: " + e.getMessage());
        }
    }

    private void registerKeyboard() {

        try {

            BluetoothHidDeviceAppSdpSettings settings =
                new BluetoothHidDeviceAppSdpSettings(
                    "PICO Virtual Keyboard",
                    "MatePad Bluetooth Keyboard",
                    "Albert",
                    (byte)0x40,
                    descriptor);

            boolean accepted = hid.registerApp(
                settings,
                null,
                null,
                getMainExecutor(),

                new BluetoothHidDevice.Callback() {

                    @Override
                    public void onAppStatusChanged(
                        BluetoothDevice device,
                        boolean registered) {

                        ready = registered;

                        if (registered) {

                            status.setText(
                                "HID siap - tekan Pair");

                        } else {

                            host = null;

                            status.setText(
                                "Bluetooth HID tidak aktif");
                        }
                    }

                    @Override
                    public void onConnectionStateChanged(
                        BluetoothDevice device,
                        int state) {

                        if (state ==
                            BluetoothProfile.STATE_CONNECTED) {

                            host = device;

                            status.setText(
                                "Terhubung: " +
                                device.getName());

                        } else if (state ==
                            BluetoothProfile.STATE_CONNECTING) {

                            status.setText(
                                "Menghubungkan...");

                        } else if (state ==
                            BluetoothProfile.STATE_DISCONNECTED) {

                            if (device.equals(host))
                                host = null;

                            status.setText(
                                "Bluetooth terputus");
                        }
                    }
                });

            if (!accepted)
                status.setText("Registrasi HID gagal");

        } catch (Exception e) {

            status.setText(
                "HID error: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(
        int request,
        int result,
        Intent data) {

        super.onActivityResult(request,result,data);

        if (request == 20) {

            if (result == RESULT_OK)
                initBluetooth();
            else
                status.setText("Aktifkan Bluetooth");
        }
    }

    private void discoverable() {

        if (!hasPermissions()) {
            checkPermissions();
            return;
        }

        if (!ready) {

            status.setText(
                "Bluetooth HID belum siap");

            return;
        }

        try {

            Intent intent = new Intent(
                BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);

            intent.putExtra(
                BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,
                120);

            startActivity(intent);

        } catch (Exception e) {

            status.setText("Pairing gagal");
        }
    }

    private void connectDevice() {

        if (!hasPermissions()) {
            checkPermissions();
            return;
        }

        if (!ready || hid == null) {

            status.setText(
                "Bluetooth HID belum siap");

            return;
        }

        try {

            ArrayList<BluetoothDevice> devices =
                new ArrayList<>(
                    adapter.getBondedDevices());

            if (devices.isEmpty()) {

                new AlertDialog.Builder(this)
                    .setTitle("Pairing Bluetooth")
                    .setMessage(
                        "Buka Bluetooth pada PICO 4 Ultra, " +
                        "kemudian cari MatePad SE.")
                    .setPositiveButton(
                        "Pair", (d,w) -> discoverable())
                    .setNegativeButton("Batal",null)
                    .show();

                return;
            }

            String[] names =
                new String[devices.size()];

            for (int i = 0; i < devices.size(); i++) {

                BluetoothDevice device = devices.get(i);

                names[i] = device.getName() +
                    "\n" + device.getAddress();
            }

            new AlertDialog.Builder(this)
                .setTitle("Pilih PICO 4 Ultra")
                .setItems(names,(dialog,index) -> {

                    try {

                        status.setText("Menghubungkan...");

                        if (!hid.connect(devices.get(index)))
                            status.setText("Koneksi gagal");

                    } catch (Exception e) {

                        status.setText("Koneksi error");
                    }

                })
                .setNegativeButton("Batal",null)
                .show();

        } catch (Exception e) {

            status.setText(
                "Gagal membaca perangkat Bluetooth");
        }
    }

    private void disconnectDevice() {

        try {

            if (hid != null && host != null) {

                hid.sendReport(host,0,new byte[8]);
                hid.disconnect(host);
            }

        } catch (Exception e) {

            status.setText("Disconnect gagal");
        }
    }

    private void sendKey(int key, boolean letter) {

        if (hid == null || host == null) {

            status.setText("Hubungkan PICO dahulu");
            return;
        }

        int modifier = 0;

        if (ctrl) modifier |= 1;
        if (alt) modifier |= 4;

        boolean useShift =
            letter ? (shift ^ caps) : shift;

        if (useShift)
            modifier |= 2;

        byte[] report = new byte[8];

        report[0] = (byte)modifier;
        report[2] = (byte)key;

        try {

            boolean sent = hid.sendReport(host,0,report);

            boolean released =
                hid.sendReport(host,0,new byte[8]);

            if (!sent || !released)
                status.setText("Pengiriman tombol gagal");

        } catch (Exception e) {

            status.setText("Bluetooth error");
        }

        shift = false;
        ctrl = false;
        alt = false;

        refreshModifiers();
    }

    private void refreshModifiers() {

        for (String name : modifiers.keySet()) {

            boolean active = false;

            switch (name) {
                case "Shift": active = shift; break;
                case "Ctrl": active = ctrl; break;
                case "Alt": active = alt; break;
                case "Caps": active = caps; break;
            }

            modifiers.get(name).setBackgroundTintList(
                ColorStateList.valueOf(
                    Color.parseColor(
                        active ? "#2563EB" : "#30343B")));
        }
    }

    private Button button(String label) {

        Button b = new Button(this);

        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(18);
        b.setPadding(0,0,0,0);
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinHeight(0);

        b.setBackgroundTintList(
            ColorStateList.valueOf(
                Color.parseColor("#30343B")));

        return b;
    }

    private void createKeyboard() {

        LinearLayout root = new LinearLayout(this);

        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(8,8,8,8);

        root.setBackgroundColor(
            Color.parseColor("#111318"));

        LinearLayout toolbar = new LinearLayout(this);

        status = new TextView(this);

        status.setText("Memulai Bluetooth...");
        status.setTextColor(Color.WHITE);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER_VERTICAL);

        toolbar.addView(status,
            new LinearLayout.LayoutParams(0,-1,1));

        Button pair = button("Pair");

        pair.setOnClickListener(
            v -> discoverable());

        toolbar.addView(pair);

        Button connect = button("Connect");

        connect.setOnClickListener(
            v -> connectDevice());

        toolbar.addView(connect);

        Button disconnect = button("Disconnect");

        disconnect.setOnClickListener(
            v -> disconnectDevice());

        toolbar.addView(disconnect);

        root.addView(toolbar,
            new LinearLayout.LayoutParams(-1,-2));

        addRow(root,new String[]{
            "Esc","F1","F2","F3","F4","F5","F6",
            "F7","F8","F9","F10","F11","F12","Del"
        });

        addRow(root,new String[]{
            "`","1","2","3","4","5","6","7",
            "8","9","0","-","=","Backspace"
        });

        addRow(root,new String[]{
            "Tab","Q","W","E","R","T","Y",
            "U","I","O","P","[","]","\\"
        });

        addRow(root,new String[]{
            "Caps","A","S","D","F","G","H","J",
            "K","L",";","'","Enter"
        });

        addRow(root,new String[]{
            "Shift","Z","X","C","V","B",
            "N","M",",",".","/","↑"
        });

        addRow(root,new String[]{
            "Ctrl","Alt","Space","←","↓","→"
        });

        setContentView(root);
    }

    private void addRow(
        LinearLayout root,
        String[] keys) {

        LinearLayout row = new LinearLayout(this);

        for (String label : keys) {

            Button b = button(label);

            float weight = 1;

            switch (label) {

                case "Space":
                    weight = 6;
                    break;

                case "Backspace":
                case "Enter":
                case "Shift":
                    weight = 1.8f;
                    break;

                case "Caps":
                case "Tab":
                    weight = 1.4f;
                    break;
            }

            LinearLayout.LayoutParams p =
                new LinearLayout.LayoutParams(
                    0,-1,weight);

            p.setMargins(2,2,2,2);

            row.addView(b,p);

            if (label.equals("Shift") ||
                label.equals("Ctrl") ||
                label.equals("Alt") ||
                label.equals("Caps")) {

                modifiers.put(label,b);
            }

            b.setOnClickListener(
                v -> handleKey(label));
        }

        root.addView(row,
            new LinearLayout.LayoutParams(-1,0,1));
    }

    private void handleKey(String key) {

        switch (key) {

            case "Shift":
                shift = !shift;
                break;

            case "Ctrl":
                ctrl = !ctrl;
                break;

            case "Alt":
                alt = !alt;
                break;

            case "Caps":
                caps = !caps;
                break;

            case "Enter": sendKey(40,false); return;
            case "Esc": sendKey(41,false); return;
            case "Backspace": sendKey(42,false); return;
            case "Tab": sendKey(43,false); return;
            case "Space": sendKey(44,false); return;
            case "Del": sendKey(76,false); return;
            case "→": sendKey(79,false); return;
            case "←": sendKey(80,false); return;
            case "↓": sendKey(81,false); return;
            case "↑": sendKey(82,false); return;

            default:

                if (key.matches("F[0-9]+")) {

                    sendKey(
                        57 + Integer.parseInt(
                            key.substring(1)),false);

                    return;
                }

                if (key.length() == 1) {

                    char c = key.charAt(0);

                    if (c >= 'A' && c <= 'Z') {

                        sendKey(c-'A'+4,true);

                    } else if (c >= '1' && c <= '9') {

                        sendKey(c-'1'+30,false);

                    } else if (c == '0') {

                        sendKey(39,false);

                    } else {

                        switch (c) {

                            case '-': sendKey(45,false); break;
                            case '=': sendKey(46,false); break;
                            case '[': sendKey(47,false); break;
                            case ']': sendKey(48,false); break;
                            case '\\': sendKey(49,false); break;
                            case ';': sendKey(51,false); break;
                            case '\'': sendKey(52,false); break;
                            case '`': sendKey(53,false); break;
                            case ',': sendKey(54,false); break;
                            case '.': sendKey(55,false); break;
                            case '/': sendKey(56,false); break;
                        }
                    }
                }

                return;
        }

        refreshModifiers();
    }

    @Override
    protected void onDestroy() {

        try {

            if (hid != null) {

                if (host != null) {

                    hid.sendReport(host,0,new byte[8]);
                    hid.disconnect(host);
                }

                hid.unregisterApp();

                if (adapter != null)
                    adapter.closeProfileProxy(
                        BluetoothProfile.HID_DEVICE,hid);
            }

        } catch (Exception ignored) {
        }

        super.onDestroy();
    }
}
