/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.scanner.download

import dev.renomerx.fsx.core.common.result.ErrorCode
import dev.renomerx.fsx.core.common.result.FsxResult
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

/**
 * Validates external download and redirect URLs before opening network connections.
 * Enforces HTTPS-only, rejects embedded userinfo credentials, blocks loopback/link-local/
 * RFC-1918 private network literal hosts, and rejects malformed redirect chains.
 */
object UrlSecurityValidator {

    const val MAX_REDIRECT_HOPS = 5

    fun validate(
        rawUrl: String,
        allowHttpForTesting: Boolean = false,
    ): FsxResult<URI> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            return FsxResult.Error(
                message = "URL is empty or contains invalid characters.",
                code = ErrorCode.INVALID_URL,
            )
        }

        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return FsxResult.Error("Malformed URL.", code = ErrorCode.INVALID_URL)

        val scheme = uri.scheme?.lowercase()
        val schemeAllowed = scheme == "https" || (allowHttpForTesting && scheme == "http")
        if (!schemeAllowed) {
            return FsxResult.Error(
                message = "Only HTTPS URLs are permitted for downloads (got: ${scheme ?: "none"}).",
                code = ErrorCode.INVALID_URL,
            )
        }

        if (!uri.rawUserInfo.isNullOrBlank()) {
            return FsxResult.Error(
                message = "URLs containing embedded credentials are rejected.",
                code = ErrorCode.INVALID_URL,
            )
        }

        val host = uri.host?.lowercase()?.trim()
        if (host.isNullOrBlank()) {
            return FsxResult.Error("URL host is missing.", code = ErrorCode.INVALID_URL)
        }

        if (isDisallowedHost(host)) {
            return FsxResult.Error(
                message = "Downloads from local or private network addresses are not permitted.",
                code = ErrorCode.INVALID_URL,
            )
        }

        return FsxResult.Success(uri)
    }

    fun resolveAndValidateRedirect(
        currentUrl: String,
        locationHeader: String?,
        allowHttpForTesting: Boolean = false,
    ): FsxResult<String> {
        val location = locationHeader?.trim()
        if (location.isNullOrBlank()) {
            return FsxResult.Error("Redirect response missing Location header.", code = ErrorCode.INVALID_URL)
        }
        val baseUri = runCatching { URI(currentUrl) }.getOrNull()
            ?: return FsxResult.Error("Invalid base URL during redirect.", code = ErrorCode.INVALID_URL)
        val resolved = runCatching { baseUri.resolve(location).toString() }.getOrNull()
            ?: return FsxResult.Error("Failed to resolve redirect URI.", code = ErrorCode.INVALID_URL)

        return when (val checked = validate(resolved, allowHttpForTesting)) {
            is FsxResult.Success -> FsxResult.Success(checked.data.toString())
            is FsxResult.Error -> checked
            is FsxResult.Loading -> FsxResult.Error("Redirect validation failed", code = ErrorCode.INVALID_URL)
        }
    }

    private fun isDisallowedHost(host: String): Boolean {
        val normalized = host.removeSurrounding("[", "]")
        if (normalized == "localhost" || normalized.endsWith(".localhost") || normalized.endsWith(".local")) {
            return true
        }
        // Only perform numeric IP checks directly to avoid DNS calls during synchronous validation
        val isNumericIpv4 = normalized.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))
        val isNumericIpv6 = normalized.contains(':')
        if (!isNumericIpv4 && !isNumericIpv6) return false

        val addr = runCatching { InetAddress.getByName(normalized) }.getOrNull() ?: return true
        return isPrivateOrReservedAddress(addr)
    }

    private fun isPrivateOrReservedAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress || addr.isMulticastAddress
        ) {
            return true
        }
        if (addr is Inet4Address) {
            val b = addr.address
            val first = b[0].toInt() and 0xFF
            val second = b[1].toInt() and 0xFF
            // 100.64.0.0/10 (CGNAT) or 0.0.0.0/8
            if (first == 0 || (first == 100 && second in 64..127)) return true
        }
        if (addr is Inet6Address) {
            val first = addr.address[0].toInt() and 0xFF
            // Unique local fc00::/7
            if ((first and 0xFE) == 0xFC) return true
        }
        return false
    }
}
