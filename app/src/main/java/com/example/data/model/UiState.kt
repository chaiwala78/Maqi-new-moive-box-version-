package com.example.data.model

/**
 * Unified UI State representation for data fetching across all screens.
 */
sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    
    data class Loading(val cachedData: Any? = null) : UiState<Nothing>
    
    data class Success<out T>(val data: T) : UiState<T>
    
    data class Error(
        val message: String,
        val canRetry: Boolean = true,
        val isOffline: Boolean = false,
        val errorType: ErrorType = ErrorType.NETWORK
    ) : UiState<Nothing>
    
    data class Empty(
        val title: String,
        val message: String,
        val actionLabel: String? = null
    ) : UiState<Nothing>
}

enum class ErrorType {
    NETWORK,
    SERVER,
    NOT_FOUND,
    TIMEOUT,
    UNKNOWN
}
