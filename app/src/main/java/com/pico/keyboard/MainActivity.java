package com.pico.keyboard;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.*;
import android.content.Intent;
import android.content.pm.PackageManager;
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

        getWindow().getDecorView().setSystemUiVisibility(
            5894);

        createKeyboard();

        adapter = BluetoothAdapter.getDefaultAdapter();

        if (adapter == null) {
            status.setText("Bluetooth tidak tersedia");
            return;
        }

        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(
                Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {

            requestPermissions(new String[]{
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE
            }, 10);

        } else {
            initBluetooth();
        }
    }

    @Override
    public void onRequestPermissionsResult(
        int request, String[] permissions, int[] results) {

        super.onRequestPermissionsResult(
            request, permissions, results);

        if (request == 10 &&
            results.length > 0 &&
            results[0] == PackageManager.PERMISSION_GRANTED) {
            initBluetooth();
        } else {
            status.setText("Izin Bluetooth diperlukan");
        }
    }

    private void initBluetooth() {
        if (!adapter.isEnabled()) {
            startActivityForResult(
                new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE),
                20);
            return;
        }

        boolean supported = adapter.getProfileProxy(
            this, new BluetoothProfile.ServiceListener() {

                @Override
                public void onServiceConnected(
                    int profile, BluetoothProfile proxy) {

                    hid = (BluetoothHidDevice) proxy;

                    BluetoothHidDeviceAppSdpSettings settings =
                        new BluetoothHidDeviceAppSdpSettings(
                            "PICO Virtual Keyboard",
                            "Tablet Bluetooth Keyboard",
                            "Albert",
                            (byte)0x40,
                            descriptor);

                    boolean accepted = hid.registerApp(
                        settings, null, null,
                        getMainExecutor(),
                        new BluetoothHidDevice.Callback() {

                            @Override
                            public void onAppStatusChanged(
                                BluetoothDevice device,
                                boolean registered) {

                                ready = registered;
                                status.setText(registered ?
                                    "Bluetooth HID siap" :
                                    "Bluetooth HID tidak aktif");
                            }

                            @Override
                            public void onConnectionStateChanged(
                                BluetoothDevice device, int state) {

                                if (state ==
                                    BluetoothProfile.STATE_CONNECTED) {

                                    host = device;
                                    status.setText(
                                        "Terhubung: " + device.getName());

                                } else if (state ==
                                    BluetoothProfile.STATE_DISCONNECTED) {

                                    host = null;
                                    status.setText("Tidak terhubung");
                                }
                            }
                        });

                    if (!accepted)
                        status.setText("Registrasi HID gagal");
                }

                @Override
                public void onServiceDisconnected(int profile) {
                    hid = null;
                    host = null;
                    ready = false;
                }
            }, BluetoothProfile.HID_DEVICE);

        if (!supported)
            status.setText("Profil Bluetooth HID tidak tersedia");
    }

    @Override
    protected void onActivityResult(
        int request, int result, Intent data) {

        super.onActivityResult(request, result, data);

        if (request == 20 && result == RESULT_OK)
            initBluetooth();
    }

    private void connectDevice() {
        if (!ready || hid == null) {
            status.setText("Bluetooth HID belum siap");
            return;
        }

        ArrayList<BluetoothDevice> devices =
            new ArrayList<>(adapter.getBondedDevices());

        if (devices.isEmpty()) {
            new AlertDialog.Builder(this)
                .setTitle("Pairing Bluetooth")
                .setMessage("Pasangkan tablet dengan PICO terlebih dahulu.")
                .setPositiveButton("Pairing", (d,w) -> discoverable())
                .setNegativeButton("Batal", null)
                .show();
            return;
        }

        String[] names = new String[devices.size()];

        for (int i = 0; i < devices.size(); i++) {
            names[i] = devices.get(i).getName()
                + " - " + devices.get(i).getAddress();
        }

        new AlertDialog.Builder(this)
            .setTitle("Pilih PICO 4 Ultra")
            .setItems(names, (dialog, index) -> {
                status.setText("Menghubungkan...");
                if (!hid.connect(devices.get(index)))
                    status.setText("Koneksi gagal dimulai");
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void discoverable() {
        Intent intent = new Intent(
            BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);

        intent.putExtra(
            BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);

        startActivity(intent);
    }

    private void sendKey(int key, boolean extraShift) {
        if (hid == null || host == null) {
            status.setText("Hubungkan PICO dahulu");
            return;
        }

        int modifier = 0;

        if (ctrl) modifier |= 1;
        if (shift || extraShift) modifier |= 2;
        if (alt) modifier |= 4;

        byte[] report = new byte[8];
        report[0] = (byte) modifier;
        report[2] = (byte) key;

        hid.sendReport(host, 0, report);
        hid.sendReport(host, 0, new byte[8]);

        shift = false;
        ctrl = false;
        alt = false;
        refreshModifiers();
    }

    private final Map<String, Button> modifiers =
        new HashMap<>();

    private void refreshModifiers() {
        for (String name : modifiers.keySet()) {
            boolean active =
                name.equals("Shift") ? shift :
                name.equals("Ctrl") ? ctrl : alt;

            modifiers.get(name).setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(
                    Color.parseColor(active ?
                        "#2563EB" : "#30343B")));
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
        b.setMinWidth(0);
        b.setBackgroundTintList(
            android.content.res.ColorStateList.valueOf(
                Color.parseColor("#30343B")));
        return b;
    }

    private void createKeyboard() {

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(8,8,8,8);
        root.setBackgroundColor(Color.parseColor("#111318"));

        LinearLayout toolbar = new LinearLayout(this);

        status = new TextView(this);
        status.setText("Memulai Bluetooth...");
        status.setTextColor(Color.WHITE);
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER_VERTICAL);

        toolbar.addView(status,
            new LinearLayout.LayoutParams(0,-1,1));

        Button pair = button("Pair");
        pair.setOnClickListener(v -> discoverable());
        toolbar.addView(pair);

        Button connect = button("Connect");
        connect.setOnClickListener(v -> connectDevice());
        toolbar.addView(connect);

        root.addView(toolbar,
            new LinearLayout.LayoutParams(-1,-2));

        addRow(root, new String[]{
            "Esc","F1","F2","F3","F4","F5","F6",
            "F7","F8","F9","F10","F11","F12","Del"
        });

        addRow(root, new String[]{
            "`","1","2","3","4","5","6","7",
            "8","9","0","-","=","Backspace"
        });

        addRow(root, new String[]{
            "Tab","Q","W","E","R","T","Y",
            "U","I","O","P","[","]","\\"
        });

        addRow(root, new String[]{
            "A","S","D","F","G","H","J",
            "K","L",";","'","Enter"
        });

        addRow(root, new String[]{
            "Shift","Z","X","C","V","B",
            "N","M",",",".","/","↑"
        });

        addRow(root, new String[]{
            "Ctrl","Alt","Space","←","↓","→"
        });

        setContentView(root);
    }

    private void addRow(
        LinearLayout root, String[] keys) {

        LinearLayout row = new LinearLayout(this);

        for (String label : keys) {
            Button b = button(label);

            float weight = label.equals("Space") ? 6 :
                label.equals("Backspace") ||
                label.equals("Enter") ||
                label.equals("Shift") ? 1.8f : 1;

            LinearLayout.LayoutParams p =
                new LinearLayout.LayoutParams(0,-1,weight);

            p.setMargins(2,2,2,2);
            row.addView(b,p);

            if (label.equals("Shift") ||
                label.equals("Ctrl") ||
                label.equals("Alt"))
                modifiers.put(label,b);

            b.setOnClickListener(v -> handleKey(label));
        }

        root.addView(row,
            new LinearLayout.LayoutParams(-1,0,1));
    }

    private void handleKey(String key) {

        switch (key) {
            case "Shift": shift = !shift; break;
            case "Ctrl": ctrl = !ctrl; break;
            case "Alt": alt = !alt; break;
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
                    sendKey(57 +
                        Integer.parseInt(key.substring(1)),false);
                    return;
                }

                if (key.length() == 1) {
                    char c = key.charAt(0);

                    if (c >= 'A' && c <= 'Z')
                        sendKey(c-'A'+4,false);
                    else if (c >= '1' && c <= '9')
                        sendKey(c-'1'+30,false);
                    else if (c == '0')
                        sendKey(39,false);
                    else {
                        String symbols = "-=[]\\";
                        int index = symbols.indexOf(c);

                        if (index >= 0)
                            sendKey(45+index,false);
                        else {
                            String other = ";'`,./";
                            index = other.indexOf(c);
                            if (index >= 0)
                                sendKey(51+index,false);
                        }
                    }
                }
                return;
        }

        refreshModifiers();
    }
}
