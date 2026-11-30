package com.trimetric.app

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

class PermissionsRationaleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = "TRI-METRIC читает только те показатели здоровья, к которым вы отдельно предоставили доступ. Данные сохраняются локально на устройстве и используются для личной аналитики."
            textSize = 18f
            setPadding(48, 48, 48, 48)
        })
    }
}
