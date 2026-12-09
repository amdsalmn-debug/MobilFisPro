package tr.projeindir.fis;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

final class Printer implements Closeable {
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb");
    private static final String[][] BLE = {
            {"0000ffe0-0000-1000-8000-00805f9b34fb", "0000ffe1-0000-1000-8000-00805f9b34fb"},
            {"0000ff00-0000-1000-8000-00805f9b34fb", "0000ff02-0000-1000-8000-00805f9b34fb"},
            {"49535343-fe7d-4ae5-8fa9-9fafd205e455", "49535343-8841-43f4-a8d4-ecbe34729bb3"},
            {"6e400001-b5a3-f393-e0a9-e50e24dcca9e", "6e400002-b5a3-f393-e0a9-e50e24dcca9e"}
    };
    private static final int READY = 100;
    private static final int FAILED = -1;
    private final ArrayBlockingQueue<Integer> events = new ArrayBlockingQueue<>(8);
    private BluetoothSocket socket;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic channel;

    static Printer connect(Context context, BluetoothDevice device, boolean ble) throws Exception {
        Printer printer = new Printer();
        try {
            if (ble) {
                printer.gatt = android.os.Build.VERSION.SDK_INT >= 23
                        ? device.connectGatt(context, false, printer.callback, BluetoothDevice.TRANSPORT_LE)
                        : device.connectGatt(context, false, printer.callback);
                if (printer.gatt == null) throw new IOException("BLE bağlantısı başlatılamadı.");
                printer.await(READY);
            } else {
                printer.socket = device.createRfcommSocketToServiceRecord(SPP);
                java.util.concurrent.ScheduledExecutorService timeout =
                        java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
                timeout.schedule(printer::close, 12, TimeUnit.SECONDS);
                try {
                    printer.socket.connect();
                } finally {
                    timeout.shutdownNow();
                }
            }
            return printer;
        } catch (Exception e) {
            printer.close();
            throw e;
        }
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt link, int status, int state) {
            if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                events.offer(FAILED);
            } else if (state == BluetoothProfile.STATE_CONNECTED && !link.discoverServices()) {
                events.offer(FAILED);
            }
        }

        @Override public void onServicesDiscovered(BluetoothGatt link, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                for (String[] profile : BLE) {
                    BluetoothGattService service = link.getService(UUID.fromString(profile[0]));
                    if (service == null) continue;
                    BluetoothGattCharacteristic candidate = service.getCharacteristic(UUID.fromString(profile[1]));
                    if (candidate != null && (candidate.getProperties() & (BluetoothGattCharacteristic.PROPERTY_WRITE
                            | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0) {
                        channel = candidate;
                        events.offer(READY);
                        return;
                    }
                }
            }
            events.offer(FAILED);
        }

        @Override public void onCharacteristicWrite(BluetoothGatt link, BluetoothGattCharacteristic value, int status) {
            if (value == channel) events.offer(status == BluetoothGatt.GATT_SUCCESS ? 0 : FAILED);
        }
    };

    private void await(int expected) throws Exception {
        Integer status = events.poll(12, TimeUnit.SECONDS);
        if (status == null || status != expected) throw new IOException("BLE yazıcı yanıt vermedi veya profil desteklenmiyor.");
    }

    void write(byte[] data) throws Exception {
        if (socket != null) {
            java.util.concurrent.ScheduledExecutorService timeout =
                    java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
            timeout.schedule(this::close, 30, TimeUnit.SECONDS);
            try {
                OutputStream out = socket.getOutputStream();
                out.write(data);
                out.flush();
            } finally {
                timeout.shutdownNow();
            }
            return;
        }
        int type = (channel.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
        channel.setWriteType(type);
        for (int offset = 0; offset < data.length; offset += 20) {
            channel.setValue(java.util.Arrays.copyOfRange(data, offset, Math.min(offset + 20, data.length)));
            if (!gatt.writeCharacteristic(channel)) throw new IOException("BLE aktarımı başlatılamadı.");
            await(0);
            if (type == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) Thread.sleep(15);
        }
    }

    @Override public void close() {
        if (socket != null) {
            try { socket.close(); } catch (IOException ignored) { }
        }
        if (gatt != null) gatt.close();
    }
}
