package com.example.plantsid

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class RegisterActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        val etEmail: EditText = findViewById(R.id.etEmailReg)
        val etPassword: EditText = findViewById(R.id.etPasswordReg)
        val etPasswordConfirm: EditText = findViewById(R.id.etPasswordRegConfirm)
        val btnRegister: Button = findViewById(R.id.btnRegister)
        val tvMessage: TextView = findViewById(R.id.tvRegisterMessage)

        btnRegister.setOnClickListener {
            val email = etEmail.text.toString()
            val password = etPassword.text.toString()
            val password2 = etPasswordConfirm.text.toString()

            if (email.isBlank() || password.isBlank() || password2.isBlank()) {
                tvMessage.text = "Uzupełnij wszystkie pola"
                return@setOnClickListener
            }

            if (password != password2) {
                tvMessage.text = "Hasła nie są takie same"
                return@setOnClickListener
            }

            if (password.length < 6) {
                tvMessage.text = "Hasło powinno mieć min. 6 znaków"
                return@setOnClickListener
            }

            val ok = AuthManager.registerUser(this, email, password)
            if (ok) {
                tvMessage.text = "Konto utworzone. Możesz się zalogować."
                finish() // wróc do ekranu logowania (LoginActivity)
            } else {
                tvMessage.text = "Użytkownik o takim e-mailu już istnieje"
            }
        }
    }
}
