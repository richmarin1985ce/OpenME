package org.openme.app
import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.*
class MainActivity : Activity() {
 override fun onCreate(savedInstanceState: Bundle?) {
 super.onCreate(savedInstanceState)
 val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24,48,24,24) }
 val sidebar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
 val header = Button(this).apply { text = "☰  OpenME"; setOnClickListener { sidebar.visibility = if(sidebar.visibility == View.VISIBLE) View.GONE else View.VISIBLE } }
 root.addView(header)
 root.addView(sidebar)
 sidebar.addView(TextView(this).apply { text = "Agents\nOpenME Core — not installed\nModels — no inference backend" })
 val spawn = Button(this).apply { text = "Spawn agent"; isEnabled = false }
 sidebar.addView(spawn)
 val log = TextView(this).apply { text = "OpenME development shell\nNo model is loaded. Inference is not yet available." }
 root.addView(log, LinearLayout.LayoutParams(-1,0,1f))
 val input = EditText(this).apply { hint = "Message OpenME"; isEnabled = false }
 root.addView(input)
 root.addView(Button(this).apply { text = "Send"; isEnabled = false })
 setContentView(root)
 }
}
