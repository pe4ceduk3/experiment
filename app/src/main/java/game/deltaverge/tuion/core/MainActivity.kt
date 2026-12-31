package game.deltaverge.tuion.core

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import game.deltaverge.tuion.rust.R
import game.deltaverge.tuion.rust.add

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val left = findViewById<EditText>(R.id.leftInput)
        val right = findViewById<EditText>(R.id.rightInput)
        val result = findViewById<TextView>(R.id.resultText)

        findViewById<Button>(R.id.addButton).setOnClickListener {
            val a = left.text.toString().toULongOrNull()
            val b = right.text.toString().toULongOrNull()
            result.text =
                if (a == null || b == null) {
                    getString(R.string.invalid_input)
                } else {
                    try {
                        getString(R.string.result_format, add(a, b).toString())
                    } catch (t: Throwable) {
                        getString(R.string.rust_error, t.message ?: t.javaClass.simpleName)
                    }
                }
        }
    }
}
