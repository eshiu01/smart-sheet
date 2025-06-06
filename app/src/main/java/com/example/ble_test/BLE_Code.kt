package com.example.ble_test

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.util.Log
import java.util.*
val service_UUID : UUID = UUID.fromString("89248E86-48D1-43DF-B25C-5C0E3DFB858F")

fun BluetoothGatt.printGattTable() {
    if (services.isEmpty()) {
        Log.d("BluetoothGatt", "No service and characteristics available, call discoverServices() first?")
        return
    }

    services.forEach { service ->
        val characteristicTable = service.characteristics.joinToString(
            separator = "\n|--",
            prefix = "|--"
        ) { char ->
            var description = "${char.uuid}:"
            val charProperties = getCharacteristicProperties(char.properties)
            println("Characteristic properties: $charProperties")
            if (char.descriptors.isNotEmpty()) {
                description += "\n" + char.descriptors.joinToString(
                    separator = "\n|------",
                    prefix = "|------"
                ) { descriptor ->
                    "uuid: ${descriptor.uuid} : ${descriptor.value}"
                }
            }
            description
        }
        Log.d("BluetoothGatt", "Service ${service.uuid}\nCharacteristics:\n$characteristicTable")
    }
}

fun getCharacteristicProperties(properties: Int): String {
    val props = mutableListOf<String>()
    if (properties and BluetoothGattCharacteristic.PROPERTY_BROADCAST > 0) props.add("BROADCAST")
    if (properties and BluetoothGattCharacteristic.PROPERTY_READ > 0) props.add("READ")
    if (properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE > 0) props.add("WRITE_NO_RESPONSE")
    if (properties and BluetoothGattCharacteristic.PROPERTY_WRITE > 0) props.add("WRITE")
    if (properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY > 0) props.add("NOTIFY")
    if (properties and BluetoothGattCharacteristic.PROPERTY_INDICATE > 0) props.add("INDICATE")
    if (properties and BluetoothGattCharacteristic.PROPERTY_SIGNED_WRITE > 0) props.add("SIGNED_WRITE")
    if (properties and BluetoothGattCharacteristic.PROPERTY_EXTENDED_PROPS > 0) props.add("EXTENDED_PROPS")
    return props.joinToString(", ")
}


