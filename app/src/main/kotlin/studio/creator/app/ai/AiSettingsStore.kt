package studio.creator.app.ai

import studio.creator.core.model.ai.AiSettings
import studio.creator.core.model.ai.AiSettingsCodec
import java.io.File
import java.io.FileOutputStream

/**
 * Keeps AI provider settings in one app-private file. The file is written owner-only on
 * Android, but the API keys are not encrypted. Anyone with root or a full backup can read them.
 */
class AiSettingsStore(private val file: File) {

    fun load(): AiSettings {
        if (!file.exists()) return AiSettings()
        val text = runCatching { file.readText() }.getOrNull() ?: return AiSettings()
        return AiSettingsCodec.decode(text)
    }

    fun save(settings: AiSettings) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(AiSettingsCodec.encode(settings).toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        runCatching {
            tmp.setReadable(false, false)
            tmp.setWritable(false, false)
            tmp.setReadable(true, true)
            tmp.setWritable(true, true)
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            if (!tmp.renameTo(file)) {
                file.writeText(AiSettingsCodec.encode(settings))
                tmp.delete()
            }
        }
    }
}
