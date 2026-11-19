package dev.escudo.app

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import dev.escudo.core.Blocklist
import dev.escudo.core.Detector

/** Pantalla mínima: confirma que la app y el módulo :core funcionan. */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val detector = Detector(Blocklist(listOf("malo.example")))
        val sample = detector.evaluate("pago.malo.example")
        setContentView(TextView(this).apply {
            setPadding(48, 96, 48, 48)
            text = "Escudo 0.1.0\nPrueba del núcleo: ${sample.host} -> ${sample.verdict}"
        })
    }
}
