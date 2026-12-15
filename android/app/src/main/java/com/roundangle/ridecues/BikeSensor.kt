package com.roundangle.ridecues

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
import android.util.Log

/** One reading from the bike. Power is in watts; resistance is Peloton's 0–100 scale. */
data class BikeReading(
    val cadenceRpm: Long,
    val powerWatts: Double,
    val resistance: Int,
    val targetResistance: Int,
    val elapsedRealtimeMs: Long,
)

/**
 * Client for the sensor service built into the Peloton OS on original (v1) bikes.
 *
 * The service (com.onepeloton.affernetservice/.AffernetService) is exported and needs no permission.
 * We speak its binder protocol by hand: register one callback, and the service then pushes a
 * BikeData parcel to it every time the bike reports.
 *
 * Protocol facts (observed on the tablet, cross-checked against the Grupetto project):
 * - service interface: com.onepeloton.affernetservice.IV1Interface
 *     transaction 1 = registerCallback(IBinder callback, String clientName)
 *     transaction 2 = unregisterCallback(IBinder callback, String clientName)
 * - callback interface: com.onepeloton.affernetservice.IV1Callback
 *     transaction 1 = onSensorDataChange(BikeData?)   (int hasData, then the parcel)
 *     transaction 2 = onSensorError(long code)
 *     transaction 3 = onCalibrationStatus(int status, boolean success, long code)
 * - BikeData starts with: long rpm, long power (centiwatts), long stepperMotorPosition,
 *   long loadCellReading, int currentResistance, int targetResistance, ... (we read only these).
 */
class BikeSensor(
    private val context: Context,
    private val onReading: (BikeReading) -> Unit,
    private val onStatus: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var service: IBinder? = null
    private var bound = false

    private val callback = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            return try {
                when (code) {
                    CB_DATA -> {
                        data.enforceInterface(CALLBACK_DESCRIPTOR)
                        if (data.readInt() != 0) {
                            val rpm = data.readLong()
                            val centiwatts = data.readLong()
                            data.readLong() // stepper motor position
                            data.readLong() // load cell reading
                            val resistance = data.readInt()
                            val target = data.readInt()
                            val r = BikeReading(rpm, centiwatts / 100.0, resistance, target, SystemClock.elapsedRealtime())
                            main.post { onReading(r) }
                        }
                        true
                    }
                    CB_ERROR -> {
                        data.enforceInterface(CALLBACK_DESCRIPTOR)
                        val err = data.readLong()
                        Log.w(TAG, "sensor error $err")
                        main.post { onStatus("Sensor error $err") }
                        true
                    }
                    CB_CALIBRATION -> {
                        data.enforceInterface(CALLBACK_DESCRIPTOR)
                        true
                    }
                    else -> super.onTransact(code, data, reply, flags)
                }
            } catch (e: Exception) {
                Log.e(TAG, "callback failed", e)
                false
            }
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            Log.w(TAG, "connected to $name")
            if (binder == null) { onStatus("Sensor service returned nothing"); return }
            service = binder
            try {
                transact(binder, TX_REGISTER)
                onStatus("Connected, waiting for data…")
            } catch (e: Exception) {
                Log.e(TAG, "register failed", e)
                onStatus("Couldn't register: ${e.message}")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            Log.w(TAG, "disconnected from $name")
            service = null
            onStatus("Sensor service disconnected")
        }

        override fun onNullBinding(name: ComponentName?) {
            onStatus("Sensor service refused the connection")
        }
    }

    fun start() {
        if (bound) return
        val intent = Intent(SERVICE_ACTION).setPackage(SERVICE_PACKAGE)
        bound = try {
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (e: SecurityException) {
            Log.e(TAG, "bind refused", e); false
        }
        onStatus(if (bound) "Connecting to bike…" else "Bike sensor service not found")
    }

    fun stop() {
        service?.let { runCatching { transact(it, TX_UNREGISTER) } }
        service = null
        if (bound) runCatching { context.unbindService(connection) }
        bound = false
    }

    private fun transact(binder: IBinder, code: Int) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(SERVICE_DESCRIPTOR)
            data.writeStrongBinder(callback)
            data.writeString(CLIENT_NAME)
            binder.transact(code, data, reply, 0)
            reply.readException()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    companion object {
        private const val TAG = "RideCuesSensor"
        private const val CLIENT_NAME = "RideCues"
        const val SERVICE_PACKAGE = "com.onepeloton.affernetservice"
        private const val SERVICE_ACTION = "com.onepeloton.affernetservice.IV1Interface"
        private const val SERVICE_DESCRIPTOR = "com.onepeloton.affernetservice.IV1Interface"
        private const val CALLBACK_DESCRIPTOR = "com.onepeloton.affernetservice.IV1Callback"
        private const val TX_REGISTER = IBinder.FIRST_CALL_TRANSACTION       // 1
        private const val TX_UNREGISTER = IBinder.FIRST_CALL_TRANSACTION + 1 // 2
        private const val CB_DATA = IBinder.FIRST_CALL_TRANSACTION
        private const val CB_ERROR = IBinder.FIRST_CALL_TRANSACTION + 1
        private const val CB_CALIBRATION = IBinder.FIRST_CALL_TRANSACTION + 2
    }
}
