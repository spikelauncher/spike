package com.cactuslauncher.model

data class JavaOptimizationPlan(
    val heapMiB: Int,
    val collector: String,
    val arguments: List<String>,
    val modJarCount: Int,
) {
    val heapLabel: String get() = heapLabel(heapMiB)
}

internal fun heapLabel(mib: Int): String = if (mib % 1024 == 0) "${mib / 1024} ГБ" else "$mib МиБ"
