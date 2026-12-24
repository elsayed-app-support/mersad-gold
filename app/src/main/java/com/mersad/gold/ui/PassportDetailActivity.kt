package com.mersad.gold.ui

import android.os.Bundle
import android.widget.LinearLayout
import com.mersad.gold.R
import com.mersad.gold.data.AppDatabase
import com.mersad.gold.data.PassportRepository
import org.json.JSONObject

class PassportDetailActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_container)
        val container = findViewById<LinearLayout>(R.id.llContainer)
        addTitle(container, getString(R.string.passport_title))

        val id = intent.getLongExtra("passportId", -1L)
        val payload = PassportRepository(AppDatabase.get(this)).passportPayload(id)
        if (payload == null) {
            addParagraph(container, "لم يُعثر على جواز الصفقة.")
            addButton(container, getString(R.string.btn_back)) { finish() }
            return
        }
        val json = runCatching { JSONObject(payload) }.getOrNull()
        if (json == null) {
            addParagraph(container, payload)
            return
        }
        val keys = json.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            addRow(container, k, json.optString(k))
        }
        addButton(container, getString(R.string.btn_back)) { finish() }
    }
}
