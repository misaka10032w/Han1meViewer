package com.yenaly.han1meviewer.util.ext

import java.security.MessageDigest

/** SHA-256 摘要，小写十六进制。 */
fun ByteArray.sha256(): String =
    MessageDigest.getInstance("SHA-256").digest(this)
        .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

fun String.sha256(): String = toByteArray().sha256()

/** SHA-256 的前 8 位。日志里用它代替原值：既能对比前后是否一致，又不泄露内容。 */
fun String.shortHash(): String = sha256().take(8)
