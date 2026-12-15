
private void applyAudioRoute() {

    if (audioManager == null) return;

    audioManager.setMode(
            AudioManager.MODE_IN_COMMUNICATION
    );

    if (Build.VERSION.SDK_INT >= 31) {

        java.util.List<AudioDeviceInfo> devices =
                audioManager.getAvailableCommunicationDevices();

        AudioDeviceInfo selectedDevice = null;

        if (speakerSelected) {

            // Speaker button: use phone speaker
            for (AudioDeviceInfo device : devices) {

                if (device.getType() ==
                        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {

                    selectedDevice = device;
                    break;
                }
            }

        } else {

            // Prefer Bluetooth headset when connected
            for (AudioDeviceInfo device : devices) {

                int type = device.getType();

                if (type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        type == AudioDeviceInfo.TYPE_BLE_HEADSET) {

                    selectedDevice = device;
                    break;
                }
            }

            // Otherwise use wired headset
            if (selectedDevice == null) {

                for (AudioDeviceInfo device : devices) {

                    int type = device.getType();

                    if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            type == AudioDeviceInfo.TYPE_USB_HEADSET) {

                        selectedDevice = device;
                        break;
                    }
                }
            }

            // Finally use phone earpiece
            if (selectedDevice == null) {

                for (AudioDeviceInfo device : devices) {

                    if (device.getType() ==
                            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) {

                        selectedDevice = device;
                        break;
                    }
                }
            }
        }

        if (selectedDevice != null) {

            audioManager.setCommunicationDevice(selectedDevice);
        }

    } else {

        // Android 11 and below

        if (speakerSelected) {

            //noinspection deprecation
            audioManager.stopBluetoothSco();

            //noinspection deprecation
            audioManager.setBluetoothScoOn(false);

            //noinspection deprecation
            audioManager.setSpeakerphoneOn(true);

        } else {

            //noinspection deprecation
            audioManager.setSpeakerphoneOn(false);

            boolean bluetoothConnected = false;

            if (Build.VERSION.SDK_INT >= 23) {

                for (AudioDeviceInfo device :
                        audioManager.getDevices(
                                AudioManager.GET_DEVICES_OUTPUTS
                        )) {

                    if (device.getType() ==
                            AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {

                        bluetoothConnected = true;
                        break;
                    }
                }
            }

            if (bluetoothConnected) {

                //noinspection deprecation
                audioManager.startBluetoothSco();

                //noinspection deprecation
                audioManager.setBluetoothScoOn(true);

            } else {

                //noinspection deprecation
                audioManager.stopBluetoothSco();

                //noinspection deprecation
                audioManager.setBluetoothScoOn(false);
            }
        }
    }
}
