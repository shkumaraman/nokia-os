package com.example

import com.example.j2me.MidpConnectionRegistry
import com.example.j2me.MidpFileConnectionSession
import com.example.j2me.MidpPermissionWaiter
import com.example.j2me.MidpSocketGuard
import com.example.j2me.MidpVirtualFileSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

class MidpSandboxIoTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun permissionWaiter_waitsForAsyncGrantAndDeny() {
        assertTrue(
            MidpPermissionWaiter.ensurePermission(
                token = "internet",
                onCheckPermission = { 1 },
                onRequestPermission = { _, _ -> fail("Should not prompt when already allowed") },
                isStillRunning = { true }
            )
        )
        assertFalse(
            MidpPermissionWaiter.ensurePermission(
                token = "file_access",
                onCheckPermission = { 0 },
                onRequestPermission = { _, _ -> fail("Should not prompt when denied/undeclared") },
                isStillRunning = { true }
            )
        )

        val granted = MidpPermissionWaiter.ensurePermission(
            token = "file_access",
            onCheckPermission = { -1 },
            onRequestPermission = { _, cb ->
                Thread {
                    Thread.sleep(60L)
                    cb(true)
                }.start()
            },
            isStillRunning = { true },
            timeoutMs = 3_000L
        )
        assertTrue(granted)

        val denied = MidpPermissionWaiter.ensurePermission(
            token = "internet",
            onCheckPermission = { -1 },
            onRequestPermission = { _, cb ->
                Thread {
                    Thread.sleep(40L)
                    cb(false)
                }.start()
            },
            isStillRunning = { true },
            timeoutMs = 3_000L
        )
        assertFalse(denied)

        val running = AtomicBoolean(true)
        Thread {
            Thread.sleep(60L)
            running.set(false)
        }.start()
        assertFalse(
            MidpPermissionWaiter.ensurePermission(
                token = "internet",
                onCheckPermission = { -1 },
                onRequestPermission = { _, _ -> },
                isStillRunning = { running.get() },
                timeoutMs = 5_000L
            )
        )
    }

    @Test
    fun virtualFileSystem_supportsCrudAndWildcardListingOnSandboxedDrives() {
        val privDir = tempFolder.newFolder("c_private")
        val sharedDir = tempFolder.newFolder("e_shared")
        val fs = MidpVirtualFileSystem(privDir, sharedDir)
        val registry = MidpConnectionRegistry()

        assertEquals(listOf("C:/", "E:/"), fs.listRoots())

        val folder = MidpFileConnectionSession(fs, "file:///E:/Notes/", registry)
        assertFalse(folder.exists())
        folder.mkdir()
        assertTrue(folder.isDirectory())

        val file = MidpFileConnectionSession(fs, "file:///E:/Notes/hello.txt", registry)
        file.create()
        file.openOutputStream().use { it.write("Nokia S40".toByteArray()) }
        assertEquals(9L, file.fileSize())
        assertEquals("Nokia S40", file.openInputStream().use { String(it.readBytes()) })

        assertEquals(listOf("hello.txt"), folder.list("*.txt", false))
        assertEquals(emptyList<String>(), folder.list("*.jpg", false))

        file.rename("renamed.txt")
        assertEquals("renamed.txt", file.path.virtualName)
        file.truncate(5L)
        assertEquals("Nokia", file.openInputStream().use { String(it.readBytes()) })

        // Verify byteOffset = 0L overwrites in place instead of truncating trailing bytes
        file.openOutputStream(0L).use { it.write("Hi".toByteArray()) }
        assertEquals("Hikia", file.openInputStream().use { String(it.readBytes()) })

        // Verify special filename chars (+, #) survive decoding without truncation
        val special = MidpFileConnectionSession(fs, "file:///E:/Notes/a+b#1.txt", registry)
        special.create()
        assertEquals("a+b#1.txt", special.path.virtualName)
        assertTrue(special.exists())
        special.delete()

        val privateFile = MidpFileConnectionSession(fs, "file:///C:/save.dat", registry)
        privateFile.create()
        assertTrue(privateFile.exists())
        assertEquals(listOf("save.dat"), MidpFileConnectionSession(fs, "file:///C:/", registry).list())

        file.delete()
        assertFalse(file.exists())
        assertTrue(file.isOpen())
        registry.closeAll()
        assertFalse(file.isOpen())
    }

    @Test
    fun virtualFileSystem_blocksTraversalAndAndroidSystemPaths() {
        val privDir = tempFolder.newFolder("c_sec")
        val sharedDir = tempFolder.newFolder("e_sec")
        val fs = MidpVirtualFileSystem(privDir, sharedDir)
        val registry = MidpConnectionRegistry()

        val blockedUrls = listOf(
            "file:///E:/../c_sec/secret.txt",
            "file:///etc/passwd",
            "file:///data/data/com.example/files/db",
            "file:///sdcard/DCIM/photo.jpg",
            "file:///storage/emulated/0/Download/a.txt",
            "file:///E:/foo\\bar.txt",
            "file:///Z:/test.txt"
        )
        for (url in blockedUrls) {
            try {
                fs.resolve(url)
                fail("Expected SecurityException for $url")
            } catch (_: SecurityException) {
                // expected
            }
        }

        val root = MidpFileConnectionSession(fs, "file:///C:/", registry)
        try {
            root.delete()
            fail("Deleting virtual drive root must throw SecurityException")
        } catch (_: SecurityException) {
            // expected
        }
        registry.closeAll()
    }

    @Test
    fun socketGuard_parsesEndpointsAndBlocksPrivateAddresses() {
        val tcp = MidpSocketGuard.parseEndpoint("socket://example.com:80")
        assertEquals("socket", tcp.scheme)
        assertEquals("example.com", tcp.host)
        assertEquals(80, tcp.port)

        val tls = MidpSocketGuard.parseEndpoint("ssl://example.com:443;interface=wifi")
        assertEquals("ssl", tls.scheme)
        assertEquals(443, tls.port)

        val v6 = MidpSocketGuard.parseEndpoint("datagram://[2606:2800:220:1:248:1893:25c8:1946]:5353")
        assertEquals("datagram", v6.scheme)
        assertEquals("2606:2800:220:1:248:1893:25c8:1946", v6.host)
        assertEquals(5353, v6.port)

        val blockedIps = listOf(
            "127.0.0.1",
            "10.0.0.5",
            "172.16.1.1",
            "192.168.1.100",
            "169.254.169.254",
            "0.0.0.0",
            "100.64.0.1",
            "::1",
            "fe80::1",
            "fc00::1",
            "fd12:3456:789a::1",
            "::ffff:127.0.0.1",
            "::ffff:192.168.0.1"
        )
        for (ip in blockedIps) {
            assertTrue("Expected $ip to be blocked", MidpSocketGuard.isBlockedAddress(InetAddress.getByName(ip)))
        }

        val publicIps = listOf(
            "93.184.216.34",
            "2606:2800:220:1:248:1893:25c8:1946"
        )
        for (ip in publicIps) {
            assertFalse("Expected $ip to be allowed", MidpSocketGuard.isBlockedAddress(InetAddress.getByName(ip)))
        }

        try {
            MidpSocketGuard.resolvePublicAddress("localhost")
            fail("localhost must be blocked")
        } catch (_: SecurityException) {
            // expected
        }
    }

    @Test
    fun mediaAndFilesPermissions_areSeparatedLikeAndroid() {
        val privDir = tempFolder.newFolder("c_perm")
        val sharedDir = tempFolder.newFolder("e_perm")
        val fs = MidpVirtualFileSystem(privDir, sharedDir)

        // Media folders & media extensions on E:/ require `media`
        assertEquals("media", fs.resolve("file:///E:/Images/photo.jpg").requiredPermissionToken)
        assertEquals("media", fs.resolve("file:///E:/Videos/clip.mp4").requiredPermissionToken)
        assertEquals("media", fs.resolve("file:///E:/Music/song.mp3").requiredPermissionToken)
        assertEquals("media", fs.resolve("file:///E:/Recordings/memo.amr").requiredPermissionToken)
        assertEquals("media", fs.resolve("file:///E:/Others/ringtone.wav").requiredPermissionToken)
        assertEquals("media", fs.resolve("file:///E:/Others/cover.png").requiredPermissionToken)

        // General files & folders and private C:/ sandbox require `file_access` ("Files")
        assertEquals("file_access", fs.resolve("file:///E:/Others/readme.txt").requiredPermissionToken)
        assertEquals("file_access", fs.resolve("file:///E:/Apps/tool.jar").requiredPermissionToken)
        assertEquals("file_access", fs.resolve("file:///E:/").requiredPermissionToken)
        assertEquals("file_access", fs.resolve("file:///C:/save.png").requiredPermissionToken)

        // Labels and MIDP token mappings match separated model
        assertEquals("Files", com.example.engine.SandboxPermission.FILE_ACCESS.label)
        assertEquals("Media", com.example.engine.SandboxPermission.MEDIA.label)
        assertEquals("Camera", com.example.engine.SandboxPermission.CAMERA.label)
        assertEquals("Microphone", com.example.engine.SandboxPermission.MICROPHONE.label)

        assertEquals(com.example.engine.SandboxPermission.MEDIA, com.example.engine.PermissionManager.mapMidpPermissionToken("images"))
        assertEquals(com.example.engine.SandboxPermission.MEDIA, com.example.engine.PermissionManager.mapMidpPermissionToken("videos"))
        assertEquals(com.example.engine.SandboxPermission.MEDIA, com.example.engine.PermissionManager.mapMidpPermissionToken("audio"))
        assertEquals(com.example.engine.SandboxPermission.MEDIA, com.example.engine.PermissionManager.mapMidpPermissionToken("media"))
        assertEquals(com.example.engine.SandboxPermission.CAMERA, com.example.engine.PermissionManager.mapMidpPermissionToken("capture://image"))
        assertEquals(com.example.engine.SandboxPermission.CAMERA, com.example.engine.PermissionManager.mapMidpPermissionToken("capture://video"))
        assertEquals(com.example.engine.SandboxPermission.MICROPHONE, com.example.engine.PermissionManager.mapMidpPermissionToken("capture://audio"))
        assertEquals(com.example.engine.SandboxPermission.FILE_ACCESS, com.example.engine.PermissionManager.mapMidpPermissionToken("javax.microedition.io.Connector.file.read"))
    }
}
