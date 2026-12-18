package com.leafai.leafdeck.domain

data class RoutedCommand(val title: String, val detail: String, val destructive: Boolean = false, val action: String)

object CommandRouter {
    fun route(input: String): RoutedCommand {
        val text = input.trim()
        val lower = text.lowercase()
        return when {
            lower == "/kernels" || lower.contains("list kernels") || lower.contains("my notebooks") -> RoutedCommand("List notebooks", "Fetch your Kaggle kernels and notebooks.", action = "kernels")
            lower == "/datasets" || lower.contains("list datasets") -> RoutedCommand("List datasets", "Fetch available Kaggle datasets.", action = "datasets")
            lower.startsWith("/status") || lower.contains("run status") -> RoutedCommand("Check run status", "Inspect a kernel's latest run status.", action = "status")
            lower.startsWith("/push") || lower.contains("start training") || lower.contains("trigger training") -> RoutedCommand("Push and run notebook", "Pushing code requires a prepared kernel metadata file and a verified upload workflow. This mobile build does not upload files yet.", action = "unsupported_push")
            lower.startsWith("/delete") || lower.contains("delete kernel") || lower.contains("delete dataset") -> RoutedCommand("Delete remote resource", "This operation is destructive and requires a separate confirmation.", true, "delete")
            lower.contains("quota") -> RoutedCommand("Local quota ledger", "Show estimated usage recorded on this device.", action = "quota")
            else -> RoutedCommand("Command not recognized", "Try /kernels, /datasets, /status owner/kernel, or /quota.", action = "help")
        }
    }
}
