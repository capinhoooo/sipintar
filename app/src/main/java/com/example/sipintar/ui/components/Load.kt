package com.example.sipintar.ui.components

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Failed(val message: String) : Load<Nothing>
    data class Ready<T>(val data: T) : Load<T>
}

val <T> Load<T>.dataOrNull: T? get() = (this as? Load.Ready)?.data
