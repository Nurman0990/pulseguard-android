package com.pulseguard.core.common.result

/**
 * Typed domain/infrastructure error hierarchy mapped from network, crypto, or local failures.
 */
sealed interface AppError {
    val message: String

    data class Network(
        val cause: Throwable? = null,
        override val message: String = cause?.localizedMessage ?: "Network connection error",
    ) : AppError

    data class Unauthorized(
        override val message: String = "Authentication required",
    ) : AppError

    data class Forbidden(
        override val message: String = "Access denied",
    ) : AppError

    data class Conflict(
        override val message: String = "Conflict or replay detected",
    ) : AppError

    data class Expired(
        override val message: String = "Challenge or resource expired",
    ) : AppError

    data class Validation(
        val details: String,
        override val message: String = details,
    ) : AppError

    data class Server(
        val code: Int,
        override val message: String = "Server error ($code)",
    ) : AppError

    data class Unknown(
        val cause: Throwable? = null,
        override val message: String = cause?.localizedMessage ?: "Unknown error",
    ) : AppError
}

/**
 * Functional result wrapper for repository and use-case boundaries.
 */
sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val error: AppError) : AppResult<Nothing>
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(transform(data))
    is AppResult.Error -> this
}

inline fun <T> AppResult<T>.onSuccess(action: (T) -> Unit): AppResult<T> {
    if (this is AppResult.Success) action(data)
    return this
}

inline fun <T> AppResult<T>.onError(action: (AppError) -> Unit): AppResult<T> {
    if (this is AppResult.Error) action(error)
    return this
}

fun <T> AppResult<T>.getOrNull(): T? = (this as? AppResult.Success)?.data
