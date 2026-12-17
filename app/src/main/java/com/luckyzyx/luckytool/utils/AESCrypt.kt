package com.luckyzyx.luckytool.utils

import android.annotation.SuppressLint
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * 字符串加密与压缩工具。
 *
 * 提供 AES 对称加解密（密文以 MIME Base64 输出）以及 zlib 压缩/解压；压缩开关必须与解密端保持一致，
 * 否则解密后会把压缩字节当作文本解码。AES 使用平台默认变换，密钥长度须为 16/24/32 字节。
 */
object AESCrypt {
    /** Cipher 变换名，取平台默认的 AES 变换（ECB/PKCS5Padding），加密与解密必须使用同一名称。 */
    private val cryptName = "AES"

    /**
     * 用 zlib 压缩字节数组。
     *
     * 适合在加密前压缩较大的文本以缩小密文；调用方需自行保证解密端用 [decompress] 还原。
     */
    fun compress(data: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(data)
        deflater.finish()
        val outputStream = ByteArrayOutputStream(data.size)
        val buffer = ByteArray(1024)
        // deflate 每次只填满缓冲区的一部分，按实际写出的字节数累积到输出流
        while (!deflater.finished()) {
            val count = deflater.deflate(buffer)
            outputStream.write(buffer, 0, count)
        }
        outputStream.close()
        return outputStream.toByteArray()
    }

    /**
     * 用 zlib 解压 [compress] 产生的字节数组。
     *
     * 输入必须是完整的 zlib 压缩数据，否则 inflate 会循环到缓冲结束或抛异常。
     */
    fun decompress(data: ByteArray): ByteArray {
        val inflater = Inflater()
        inflater.setInput(data)
        val outputStream = ByteArrayOutputStream(data.size)
        val buffer = ByteArray(1024)
        // 与压缩端对应：按 inflate 实际产出的字节数写入输出流，直到流结束标记
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            outputStream.write(buffer, 0, count)
        }
        outputStream.close()
        return outputStream.toByteArray()
    }

    /**
     * AES 加密并输出 MIME Base64 字符串。
     *
     * @param data 待加密的明文字符串，按平台默认字符集编码为字节
     * @param key 16/24/32 字节的 AES 密钥，默认使用 [CommandUtils.aesCryptKey]
     * @param compress 是否在加密前先用 [compress] 压缩明文；解密时必须传相同的值
     * @return 加密后字节的 Base64 文本
     */
    @SuppressLint("GetInstance")
    fun encrypt(
        data: String, key: String = CommandUtils.aesCryptKey,
        compress: Boolean = false
    ): String {
        //初始化cipher对象
        val cipher = Cipher.getInstance(cryptName)
        // 生成密钥
        val keySpec = SecretKeySpec(key.toByteArray(), cryptName)
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        // 按 compress 开关决定是否先压缩明文，再执行加密
        val bytes = if (compress) compress(data.toByteArray()) else data.toByteArray()
        val encrypt = cipher.doFinal(bytes)
        val result = Base64.getMimeEncoder().encode(encrypt)

        return String(result)
    }

    /**
     * AES 解密 [encrypt] 产生的 Base64 密文。
     *
     * @param data 待解密的 Base64 密文
     * @param key 与加密端一致的 AES 密钥，默认使用 [CommandUtils.aesCryptKey]
     * @param compress 加密时是否启用过压缩；为 true 时解密后再 [decompress]
     * @return 还原出的明文字符串
     */
    @SuppressLint("GetInstance")
    fun decrypt(
        data: String, key: String = CommandUtils.aesCryptKey,
        compress: Boolean = false
    ): String {
        //初始化cipher对象
        val cipher = Cipher.getInstance(cryptName)
        // 生成密钥
        val keySpec = SecretKeySpec(key.toByteArray(), cryptName)
        cipher.init(Cipher.DECRYPT_MODE, keySpec)
        // 先用 MIME Base64 解码取回密文字节，再交给 Cipher 解密
        val encrypt = cipher.doFinal(Base64.getMimeDecoder().decode(data.toByteArray()))
        val bytes = if (compress) decompress(encrypt) else encrypt
        // 密文已还原为原始明文字节；这里的 Base64 仅用于密文传输，解码后直接按默认字符集转回字符串
        return String(bytes)
    }

    /**
     * 仅做 Base64 编码（不加密），输出 MIME 换行格式。
     *
     * 只用于混淆/传输明文，不具备任何机密性；需要保密请改用 [encrypt]。
     */
    fun baseEntrypt(data: String): String {
        val encrypt = Base64.getMimeEncoder().encode(data.toByteArray())
        return String(encrypt)
    }

    /**
     * 还原 [baseEntrypt] 产生的 Base64 文本。
     *
     * 输入不是合法 Base64 时会抛 IllegalArgumentException，由调用方决定是否兜底。
     */
    fun baseDetrypt(data: String): String {
        val decrypt = Base64.getMimeDecoder().decode(data.toByteArray())
        return String(decrypt)
    }
}