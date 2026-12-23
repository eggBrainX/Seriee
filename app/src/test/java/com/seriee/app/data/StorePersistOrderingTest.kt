package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Regression tests for whole-snapshot persist ordering (an older async
 * snapshot must never roll back a newer apply/commit) and for SecretStore
 * preserving unreadable ciphertext across saves after a Keystore or
 * decrypt failure.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StorePersistOrderingTest {

    private fun aesKey(): SecretKey =
        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    @Test
    fun `rapid applies and a commit persist in edit order without rollback`() {
        val persisted = Collections.synchronizedList(mutableListOf<Map<String, Any?>>())
        val firstPersistEntered = CountDownLatch(1)
        val releaseFirstPersist = CountDownLatch(1)
        var persistCalls = 0
        val prefs = SnapshotSharedPreferences(initial = emptyMap(), persist = { snap ->
            synchronized(persisted) {
                persistCalls++
                if (persistCalls == 1) {
                    firstPersistEntered.countDown()
                    // Hold the first (oldest) persist open while newer
                    // edits queue behind it.
                    releaseFirstPersist.await(5, TimeUnit.SECONDS)
                }
                persisted.add(snap)
            }
            true
        })

        prefs.edit().putInt("value", 1).apply()
        assertTrue(firstPersistEntered.await(5, TimeUnit.SECONDS))
        prefs.edit().putInt("value", 2).apply()

        var commitResult: Boolean? = null
        val commitThread = Thread {
            commitResult = prefs.edit().putInt("value", 3).commit()
        }
        commitThread.start()
        // Wait until the commit edit has landed in memory (generation 3)
        // while the older persist is still held; a fixed sleep would
        // race the commit thread's first scheduling, and releasing
        // before generation 3 is stamped would let the queued apply
        // (2) persist as the then-newest snapshot.
        val deadline = System.currentTimeMillis() + 5_000
        while (prefs.getInt("value", 0) != 3 && System.currentTimeMillis() < deadline) {
            Thread.sleep(5)
        }
        assertEquals(3, prefs.getInt("value", 0))
        // The commit cannot complete while the older persist is held.
        assertTrue(commitThread.isAlive)

        releaseFirstPersist.countDown()
        commitThread.join(5_000)
        assertFalse(commitThread.isAlive)
        assertEquals(true, commitResult)

        val values = synchronized(persisted) { persisted.map { it["value"] as Int } }
        // Hunt8 D1: the queued apply (2) is superseded by the commit (3)
        // behind it, so it coalesces away instead of rewriting the whole
        // snapshot; the commit still persists its own (newer) snapshot.
        assertEquals(listOf(1, 3), values)
    }

    @Test
    fun `rapid applies coalesce to the newest queued snapshot`() {
        val persisted = Collections.synchronizedList(mutableListOf<Map<String, Any?>>())
        val firstPersistEntered = CountDownLatch(1)
        val releaseFirstPersist = CountDownLatch(1)
        var persistCalls = 0
        val prefs = SnapshotSharedPreferences(initial = emptyMap(), persist = { snap ->
            synchronized(persisted) {
                persistCalls++
                if (persistCalls == 1) {
                    firstPersistEntered.countDown()
                    releaseFirstPersist.await(5, TimeUnit.SECONDS)
                }
                persisted.add(snap)
            }
            true
        })

        prefs.edit().putInt("value", 1).apply()
        assertTrue(firstPersistEntered.await(5, TimeUnit.SECONDS))
        // Slider-style burst queued behind the in-flight write.
        for (value in 2..50) prefs.edit().putInt("value", value).apply()
        // A commit after the burst must not wait behind 49 whole-file
        // rewrites, and must itself be durable when it returns. Stamp
        // the commit edit while the first write is still held: releasing
        // first would let the persist thread drain the queue and write
        // 50 (still the newest edit at that moment, so legitimately
        // persisted) before 51 is even stamped — the main-CI failure
        // this ordering removes (expected [1, 51], was [1, 50, 51]).
        var commitResult: Boolean? = null
        val commitThread = Thread {
            commitResult = prefs.edit().putInt("value", 51).commit()
        }
        commitThread.start()
        val deadline = System.currentTimeMillis() + 5_000
        while (prefs.getInt("value", 0) != 51 && System.currentTimeMillis() < deadline) {
            Thread.sleep(5)
        }
        assertEquals(51, prefs.getInt("value", 0))
        releaseFirstPersist.countDown()
        commitThread.join(5_000)
        assertFalse(commitThread.isAlive)
        assertEquals(true, commitResult)

        val values = synchronized(persisted) { persisted.map { it["value"] as Int } }
        assertEquals(listOf(1, 51), values)
    }

    @Test
    fun `commit superseded by a newer apply persists the newer snapshot`() {
        val persisted = Collections.synchronizedList(mutableListOf<Map<String, Any?>>())
        val firstPersistEntered = CountDownLatch(1)
        val releaseFirstPersist = CountDownLatch(1)
        var persistCalls = 0
        val prefs = SnapshotSharedPreferences(initial = emptyMap(), persist = { snap ->
            synchronized(persisted) {
                persistCalls++
                if (persistCalls == 1) {
                    firstPersistEntered.countDown()
                    releaseFirstPersist.await(5, TimeUnit.SECONDS)
                }
                persisted.add(snap)
            }
            true
        })

        prefs.edit().putInt("value", 1).apply()
        assertTrue(firstPersistEntered.await(5, TimeUnit.SECONDS))
        var commitResult: Boolean? = null
        val commitThread = Thread {
            commitResult = prefs.edit().putInt("value", 2).commit()
        }
        commitThread.start()
        // Wait until the commit edit has landed in memory (generation 2),
        // then supersede it with a newer apply before releasing write 1.
        val deadline = System.currentTimeMillis() + 5_000
        while (prefs.getInt("value", 0) != 2 && System.currentTimeMillis() < deadline) {
            Thread.sleep(5)
        }
        assertEquals(2, prefs.getInt("value", 0))
        prefs.edit().putInt("value", 3).apply()
        releaseFirstPersist.countDown()
        commitThread.join(5_000)
        assertFalse(commitThread.isAlive)
        assertEquals(true, commitResult)
        // The commit returned only once a snapshot covering its edit was
        // durable: the newer one it was superseded by.
        val values = synchronized(persisted) { persisted.map { it["value"] as Int } }
        assertEquals(listOf(1, 3), values)
    }

    @Test
    fun `concurrent applies never persist a snapshot older than one already written`() {
        val persisted = Collections.synchronizedList(mutableListOf<Map<String, Any?>>())
        val prefs = SnapshotSharedPreferences(initial = emptyMap(), persist = { snap ->
            persisted.add(snap)
            true
        })

        val threads = (0 until 50).map { i ->
            Thread { prefs.edit().putInt("key_$i", i).apply() }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join(5_000) }
        assertTrue(prefs.edit().putBoolean("done", true).commit())

        val sizes = synchronized(persisted) { persisted.map { it.size } }
        assertEquals(sizes.sorted(), sizes)
        val last = synchronized(persisted) { persisted.last() }
        assertEquals(51, last.size)
        assertEquals(true, last["done"])
    }

    @Test
    fun `commit from the persist thread does not deadlock and wins over the in-flight write`() {
        val persisted = Collections.synchronizedList(mutableListOf<Map<String, Any?>>())
        lateinit var prefs: SnapshotSharedPreferences
        var reentered = false
        prefs = SnapshotSharedPreferences(initial = emptyMap(), persist = { snap ->
            if (!reentered) {
                reentered = true
                // Reentrant commit on the persist thread: must run
                // inline, not queue behind itself.
                assertTrue(prefs.edit().putInt("value", 2).commit())
            }
            persisted.add(snap)
            true
        })

        assertTrue(prefs.edit().putInt("value", 1).commit())
        // The inline newer write landed during the older one; the final
        // persisted snapshot must be the newer value, not the stale one.
        val last = synchronized(persisted) { persisted.last() }
        assertEquals(2, last["value"])
        assertEquals(2, prefs.getInt("value", 0))
    }

    @Test
    fun `entry that fails to decrypt is preserved verbatim across saves`() {
        val key = aesKey()
        val stored = SecretStore.buildSecretEntries(
            mapOf("k1" to "v1", "k2" to "v2"), key, emptyMap(),
        ).toMutableMap()
        val tampered = android.util.Base64.encodeToString(ByteArray(32), android.util.Base64.NO_WRAP)
        stored["k2"] = tampered

        val loaded = SecretStore.loadSecrets(stored, key)
        assertEquals(mapOf<String, Any?>("k1" to "v1"), loaded.initial)
        assertEquals(mapOf<String, Any>("k2" to tampered), loaded.unreadable)

        // Saving another key must not destroy the unreadable entry.
        val entries = SecretStore.buildSecretEntries(
            loaded.initial + ("k3" to "v3"), key, loaded.unreadable,
        )
        assertEquals(tampered, entries["k2"])
        val reloaded = SecretStore.loadSecrets(entries, key)
        assertEquals("v1", reloaded.initial["k1"])
        assertEquals("v3", reloaded.initial["k3"])
        assertEquals(tampered, reloaded.unreadable["k2"])
    }

    @Test
    fun `saving while the key is unavailable preserves ciphertext and stays readable`() {
        val key = aesKey()
        val stored = SecretStore.buildSecretEntries(
            mapOf("k1" to "v1", "k2" to "v2"), key, emptyMap(),
        )
        val ciphertextK1 = stored["k1"]
        val ciphertextK2 = stored["k2"]

        val loaded = SecretStore.loadSecrets(stored, null)
        assertTrue(loaded.initial.isEmpty())
        assertEquals(ciphertextK1, loaded.unreadable["k1"])
        assertEquals(ciphertextK2, loaded.unreadable["k2"])

        val unreadable = SecretStore.UnreadableSecretEntries(loaded.unreadable)
        var captured: Map<String, Any> = emptyMap()
        val prefs = SnapshotSharedPreferences(
            initial = loaded.initial,
            persist = { snap ->
                captured = SecretStore.buildSecretEntries(snap, null, unreadable.snapshot())
                true
            },
            onFlush = unreadable::onFlush,
        )

        // A new save without a key: old ciphertext verbatim, mode stays
        // encrypted, the new value under a plain entry name.
        assertTrue(prefs.edit().putString("k3", "v3").commit())
        assertEquals(ciphertextK1, captured["k1"])
        assertEquals(ciphertextK2, captured["k2"])
        assertEquals("v3", captured[SecretStore.PLAIN_ENTRY_PREFIX + "k3"])
        assertEquals("encrypted", captured["__secrets_mode_v2"])

        // Key returns: everything readable, plain entry included.
        val recovered = SecretStore.loadSecrets(captured, key)
        assertEquals("v1", recovered.initial["k1"])
        assertEquals("v2", recovered.initial["k2"])
        assertEquals("v3", recovered.initial["k3"])
        assertTrue(recovered.unreadable.isEmpty())

        // Key still unavailable: the plain entry reads back, ciphertext
        // stays preserved.
        val stillLocked = SecretStore.loadSecrets(captured, null)
        assertEquals(mapOf<String, Any?>("k3" to "v3"), stillLocked.initial)
        assertEquals(ciphertextK1, stillLocked.unreadable["k1"])
        assertEquals(ciphertextK2, stillLocked.unreadable["k2"])

        // Explicit overwrite of an unreadable key replaces its ciphertext.
        assertTrue(prefs.edit().putString("k1", "new-v1").commit())
        assertFalse(captured.containsKey("k1"))
        assertEquals("new-v1", captured[SecretStore.PLAIN_ENTRY_PREFIX + "k1"])
        assertEquals(ciphertextK2, captured["k2"])

        // Explicit delete of an unreadable key drops its ciphertext.
        // Nothing preserved remains, so the store returns to plain mode
        // with values under their real names.
        assertTrue(prefs.edit().remove("k2").commit())
        assertFalse(captured.containsKey("k2"))
        assertEquals("new-v1", captured["k1"])
        assertEquals("v3", captured["k3"])
        assertEquals("plain", captured["__secrets_mode_v2"])
    }

    @Test
    fun `clear drops preserved ciphertext`() {
        val key = aesKey()
        val stored = SecretStore.buildSecretEntries(mapOf("k1" to "v1"), key, emptyMap())
        val loaded = SecretStore.loadSecrets(stored, null)
        val unreadable = SecretStore.UnreadableSecretEntries(loaded.unreadable)
        var captured: Map<String, Any> = emptyMap()
        val prefs = SnapshotSharedPreferences(
            initial = loaded.initial,
            persist = { snap ->
                captured = SecretStore.buildSecretEntries(snap, null, unreadable.snapshot())
                true
            },
            onFlush = unreadable::onFlush,
        )

        assertTrue(prefs.edit().clear().commit())
        assertFalse(captured.containsKey("k1"))
        assertEquals("plain", captured["__secrets_mode_v2"])
    }
}
