package com.ismartcoding.plain.ui.platform.files

import androidx.compose.ui.text.TextMeasurer
import com.ismartcoding.plain.lib.logcat.LogCat
import platform.UIKit.UISimpleTextPrintFormatter
import platform.UIKit.UIPrintInfo
import platform.UIKit.UIPrintInteractionController
import platform.UIKit.UIApplication

actual fun printText(textMeasurer: TextMeasurer, jobName: String, content: String) {
    val controller = UIPrintInteractionController.sharedPrintController()
    val info = UIPrintInfo.printInfo()
    info.jobName = jobName
    controller.printInfo = info
    val formatter = UISimpleTextPrintFormatter(content)
    formatter.startPage = 0
    controller.printFormatter = formatter
    if (UIApplication.sharedApplication.keyWindow?.rootViewController == null) {
        LogCat.e("printText: no root UIViewController available")
        return
    }
    controller.presentAnimated(true, completionHandler = { _, completed, error ->
        if (error != null) {
            LogCat.e("printText: ${error.localizedDescription}")
        } else if (completed) {
            LogCat.d("printText: completed")
        }
    })
}
