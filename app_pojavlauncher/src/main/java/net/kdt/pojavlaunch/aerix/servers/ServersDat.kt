package net.kdt.pojavlaunch.aerix.servers

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/** Reads and writes Minecraft's servers.dat (uncompressed NBT) so servers added in the launcher show up in the game's list. */
object ServersDat {
    private class Tag(val type: Int, val value: Any?)

    private fun readPayload(t: Int, i: DataInputStream, depth: Int = 0): Any? {
        require(depth < 32)
        return when (t) {
            1 -> i.readByte(); 2 -> i.readShort(); 3 -> i.readInt(); 4 -> i.readLong()
            5 -> i.readFloat(); 6 -> i.readDouble()
            7 -> ByteArray(i.readInt().also { require(it in 0..1_000_000) }).also { i.readFully(it) }
            8 -> i.readUTF()
            9 -> { val et = i.readUnsignedByte(); val n = i.readInt(); require(n in 0..100_000)
                ArrayList<Any?>().also { l -> repeat(n) { l.add(readPayload(et, i, depth + 1)) } }.let { Pair(et, it) } }
            10 -> { val m = LinkedHashMap<String, Tag>()
                while (true) { val ct = i.readUnsignedByte(); if (ct == 0) break; val name = i.readUTF(); m[name] = Tag(ct, readPayload(ct, i, depth + 1)) }; m }
            11 -> IntArray(i.readInt().also { require(it in 0..1_000_000) }) { i.readInt() }
            12 -> LongArray(i.readInt().also { require(it in 0..1_000_000) }) { i.readLong() }
            else -> error("bad tag $t")
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun writePayload(t: Int, v: Any?, o: DataOutputStream) {
        when (t) {
            1 -> o.writeByte((v as Byte).toInt()); 2 -> o.writeShort((v as Short).toInt()); 3 -> o.writeInt(v as Int); 4 -> o.writeLong(v as Long)
            5 -> o.writeFloat(v as Float); 6 -> o.writeDouble(v as Double)
            7 -> { val b = v as ByteArray; o.writeInt(b.size); o.write(b) }
            8 -> o.writeUTF(v as String)
            9 -> { val p = v as Pair<Int, List<Any?>>; o.writeByte(p.first); o.writeInt(p.second.size); p.second.forEach { writePayload(p.first, it, o) } }
            10 -> { (v as Map<String, Tag>).forEach { (k, tag) -> o.writeByte(tag.type); o.writeUTF(k); writePayload(tag.type, tag.value, o) }; o.writeByte(0) }
            11 -> { val a = v as IntArray; o.writeInt(a.size); a.forEach { o.writeInt(it) } }
            12 -> { val a = v as LongArray; o.writeInt(a.size); a.forEach { o.writeLong(it) } }
        }
    }

    /** Adds [name]/[ip] to <gameDir>/servers.dat unless that address is already there. Returns false when it already existed. */
    @Suppress("UNCHECKED_CAST")
    fun add(gameDir: File, name: String, ip: String): Boolean {
        val file = File(gameDir, "servers.dat")
        var root: MutableMap<String, Tag> = LinkedHashMap()
        if (file.isFile && file.length() > 0) {
            runCatching {
                DataInputStream(ByteArrayInputStream(file.readBytes())).use { i ->
                    require(i.readUnsignedByte() == 10); i.readUTF()
                    root = readPayload(10, i) as MutableMap<String, Tag>
                }
            }.onFailure { file.copyTo(File(gameDir, "servers.dat.blanc-backup"), overwrite = true); root = LinkedHashMap() }
        }
        val listTag = root["servers"]
        val entries = ArrayList<Any?>((listTag?.value as? Pair<Int, List<Any?>>)?.second ?: emptyList())
        if (entries.any { ((it as? Map<String, Tag>)?.get("ip")?.value as? String)?.equals(ip, true) == true }) return false
        entries.add(LinkedHashMap<String, Tag>().apply { put("ip", Tag(8, ip)); put("name", Tag(8, name)) })
        root["servers"] = Tag(9, Pair(10, entries))
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { o -> o.writeByte(10); o.writeUTF(""); writePayload(10, root, o) }
        gameDir.mkdirs()
        val tmp = File(gameDir, "servers.dat.tmp"); tmp.writeBytes(out.toByteArray()); tmp.renameTo(file)
        return true
    }
}
