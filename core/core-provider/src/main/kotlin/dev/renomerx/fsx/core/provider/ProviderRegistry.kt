/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.result.ErrorCode

data class ProviderStatusEntry(
    val providerType: ProviderType,
    val displayName: String,
    val priority: Int,
    val enabled: Boolean,
    val availability: ProviderAvailability,
    val health: ProviderHealth,
    val capabilities: Set<ProviderCapability>,
)

/**
 * Central registry managing provider registration, priority ordering,
 * manual enable/disable flags, capability routing, and transient health/rate-limit state.
 */
class ProviderRegistry(
    providers: List<MusicProvider>,
    initialPriorityOrder: List<ProviderType> = DEFAULT_PRIORITY_ORDER,
    disabledProviders: Set<ProviderType> = emptySet(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    companion object {
        val DEFAULT_PRIORITY_ORDER = listOf(
            ProviderType.JAMENDO,
            ProviderType.SPOTIFY,
            ProviderType.SPOTIDOWN,
            ProviderType.SOUNDCLOUD,
            ProviderType.LOCAL,
        )
        private const val FAILURE_COOLDOWN_MS = 60_000L
        private const val MAX_CONSECUTIVE_FAILURES = 3
    }

    private val providersByType = providers.associateBy { it.providerType }
    private var priorityOrder: List<ProviderType> = initialPriorityOrder
    private val disabled: MutableSet<ProviderType> = disabledProviders.toMutableSet()
    private val healthMap: MutableMap<ProviderType, ProviderHealth> = mutableMapOf()

    @Synchronized
    fun setProviderEnabled(type: ProviderType, enabled: Boolean) {
        if (enabled) disabled.remove(type) else disabled.add(type)
    }

    @Synchronized
    fun isProviderEnabled(type: ProviderType): Boolean = type !in disabled

    @Synchronized
    fun setPriorityOrder(order: List<ProviderType>) {
        priorityOrder = order.distinct()
    }

    fun getProvider(type: ProviderType): MusicProvider? = providersByType[type]

    @Synchronized
    fun orderedProviders(): List<MusicProvider> {
        val rankMap = priorityOrder.withIndex().associate { it.value to it.index }
        return providersByType.values.sortedBy { rankMap[it.providerType] ?: Int.MAX_VALUE }
    }

    @Synchronized
    fun reportSuccess(type: ProviderType) {
        healthMap[type] = ProviderHealth(provider = type)
    }

    @Synchronized
    fun reportFailure(
        type: ProviderType,
        errorCode: ErrorCode,
        message: String,
        retryAfterSeconds: Long? = null,
    ) {
        val now = clockMs()
        val previous = healthMap[type] ?: ProviderHealth(provider = type)
        val cooldownMs = when {
            errorCode == ErrorCode.RATE_LIMITED && retryAfterSeconds != null -> retryAfterSeconds * 1_000L
            errorCode == ErrorCode.RATE_LIMITED -> 30_000L
            previous.consecutiveFailures + 1 >= MAX_CONSECUTIVE_FAILURES -> FAILURE_COOLDOWN_MS
            else -> 0L
        }
        healthMap[type] = previous.copy(
            consecutiveFailures = previous.consecutiveFailures + 1,
            lastFailureAtMs = now,
            rateLimitedUntilMs = if (cooldownMs > 0L) now + cooldownMs else previous.rateLimitedUntilMs,
            lastError = message,
        )
    }

    @Synchronized
    fun getHealth(type: ProviderType): ProviderHealth =
        healthMap[type] ?: ProviderHealth(provider = type)

    suspend fun getAvailability(type: ProviderType): ProviderAvailability {
        val provider = providersByType[type]
            ?: return ProviderAvailability.Unavailable("Provider $type is not registered")

        if (!isProviderEnabled(type)) {
            return ProviderAvailability.Disabled("${provider.displayName} is disabled in settings")
        }

        val now = clockMs()
        val health = getHealth(type)
        val blockedUntil = health.rateLimitedUntilMs
        if (blockedUntil != null && now < blockedUntil) {
            val remainingSec = ((blockedUntil - now) / 1000L).coerceAtLeast(1L)
            return ProviderAvailability.RateLimited(
                retryAfterSeconds = remainingSec,
                reason = health.lastError ?: "${provider.displayName} temporarily backed off",
            )
        }

        return if (provider is AudioSourceProvider) {
            provider.availability()
        } else if (!provider.isConfigured) {
            ProviderAvailability.Unconfigured("${provider.displayName} is not configured")
        } else {
            ProviderAvailability.Available
        }
    }

    suspend fun resolveSearchProviders(filter: List<ProviderType> = emptyList()): List<MusicProvider> {
        return orderedProviders().filter { provider ->
            (filter.isEmpty() || provider.providerType in filter) &&
                provider.supportsSearch &&
                getAvailability(provider.providerType).isUsable
        }
    }

    suspend fun resolveDownloadProviders(filter: List<ProviderType> = emptyList()): List<MusicProvider> {
        return orderedProviders().filter { provider ->
            (filter.isEmpty() || provider.providerType in filter) &&
                provider.supportsDownload &&
                getAvailability(provider.providerType).isUsable
        }
    }

    suspend fun resolveLinkProviders(): List<AudioSourceProvider> {
        return orderedProviders()
            .filterIsInstance<AudioSourceProvider>()
            .filter { provider ->
                provider.capabilities.supports(ProviderCapability.LINK_RESOLUTION) &&
                    getAvailability(provider.providerType).isUsable
            }
    }

    suspend fun statusSnapshot(): List<ProviderStatusEntry> {
        return orderedProviders().mapIndexed { index, provider ->
            val caps = if (provider is AudioSourceProvider) {
                provider.capabilities.capabilities
            } else {
                buildSet {
                    if (provider.supportsSearch) add(ProviderCapability.SEARCH_TRACKS)
                    if (provider.supportsStream) add(ProviderCapability.STREAM)
                    if (provider.supportsDownload) add(ProviderCapability.DOWNLOAD)
                }
            }
            ProviderStatusEntry(
                providerType = provider.providerType,
                displayName = provider.displayName,
                priority = index,
                enabled = isProviderEnabled(provider.providerType),
                availability = getAvailability(provider.providerType),
                health = getHealth(provider.providerType),
                capabilities = caps,
            )
        }
    }
}
