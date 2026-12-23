package com.tivimax.player.data.epg

import com.tivimax.player.data.local.entity.EpgProgramEntity
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Ayrıştırılan programların ara dosyası. Uzun süren ayrıştırma veritabanı kilidi tutulmadan buraya yazılır;
 * veritabanı işlemi yalnız hazır kayıtları okuyup ekler. Hiçbir zaman belleğe tamamen alınmaz.
 */
internal class EpgStagingFile(private val file: File) {

    inner class Writer : Closeable {
        private val out = DataOutputStream(file.outputStream().buffered(64 * 1024))

        fun add(p: EpgProgramEntity) {
            out.writeUTF(p.channelEpgId)
            out.writeLong(p.startMs)
            out.writeLong(p.endMs)
            // writeUTF en çok 64 KB alır; açıklama ayrıştırıcıda zaten kısaltılıyor
            out.writeUTF(p.title.take(XmltvParser.MAX_DESCRIPTION_CHARS))
            out.writeBoolean(p.description != null)
            p.description?.let { out.writeUTF(it) }
        }

        override fun close() = out.close()
    }

    /** [count] kaydı [batchSize]'lık partilerle verir. */
    inline fun readBatches(count: Int, batchSize: Int, onBatch: (List<EpgProgramEntity>) -> Unit) {
        open().use { input ->
            var left = count
            while (left > 0) {
                val size = minOf(left, batchSize)
                onBatch(List(size) { readProgram(input) })
                left -= size
            }
        }
    }

    fun open(): DataInputStream = DataInputStream(file.inputStream().buffered(64 * 1024))

    fun readProgram(input: DataInputStream) = EpgProgramEntity(
        channelEpgId = input.readUTF(),
        startMs = input.readLong(),
        endMs = input.readLong(),
        title = input.readUTF(),
        description = if (input.readBoolean()) input.readUTF() else null
    )
}
