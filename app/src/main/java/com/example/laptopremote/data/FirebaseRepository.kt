package com.example.laptopremote.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import org.webrtc.SessionDescription

class FirebaseRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    fun currentUid(): String? = auth.currentUser?.uid

    suspend fun listDevices(): List<LaptopDevice> {
        val uid = currentUid() ?: error("Sign in first.")
        val snap = db.collection("users").document(uid).collection("devices").get().await()
        return snap.documents.map { d ->
            LaptopDevice(
                id = d.id,
                name = d.getString("name") ?: d.id,
                os = d.getString("os") ?: "windows",
                online = d.getBoolean("online") ?: false,
                pinHash = d.getString("pinHash") ?: "",
                lastSeen = d.get("lastSeen")
            )
        }
    }

    suspend fun pairWithPin(pin: String): LaptopDevice {
        require(pin.matches(Regex("\\d{6}"))) { "Enter the 6-digit PIN shown on the laptop." }
        val devices = listDevices()
        val matches = devices.filter { it.pinHash.isNotBlank() && PinHasher.hash(it.id, pin) == it.pinHash }
        if (matches.isEmpty()) error("No laptop matched this PIN in your signed-in account. Check the PIN and account.")
        if (matches.size > 1) error("More than one laptop matched. Ask the host to use a unique PIN.")
        return matches.first()
    }

    suspend fun createRequest(device: LaptopDevice): String {
        val uid = currentUid() ?: error("Sign in first.")
        if (!device.online) error("This laptop is offline.")
        val ref = db.collection("sessions").document()
        ref.set(
            mapOf(
                "deviceId" to device.id,
                "uid" to uid,
                "status" to "requesting",
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
        return ref.id
    }

    suspend fun setOffer(sessionId: String, offer: SessionDescription) {
        db.collection("sessions").document(sessionId).set(
            mapOf("offer" to mapOf("type" to offer.type.canonicalForm(), "sdp" to offer.description)),
            SetOptions.merge()
        ).await()
    }

    suspend fun getSession(sessionId: String) =
        db.collection("sessions").document(sessionId).get().await()

    fun listenSession(sessionId: String, onUpdate: (com.google.firebase.firestore.DocumentSnapshot) -> Unit) =
        db.collection("sessions").document(sessionId).addSnapshotListener { snap, err ->
            if (err == null && snap != null) onUpdate(snap)
        }

    fun listenCandidates(sessionId: String, collection: String, onCandidate: (Map<String, Any>) -> Unit) =
        db.collection("sessions").document(sessionId).collection(collection)
            .addSnapshotListener { snap, err ->
                if (err == null && snap != null) snap.documentChanges.forEach { change ->
                    if (change.type.name == "ADDED") onCandidate(change.document.data)
                }
            }

    suspend fun addPhoneCandidate(sessionId: String, candidate: Map<String, Any>) {
        db.collection("sessions").document(sessionId).collection("phoneCandidates").add(candidate).await()
    }

    suspend fun endSession(sessionId: String) {
        db.collection("sessions").document(sessionId).set(mapOf("status" to "ended"), SetOptions.merge()).await()
    }
}
