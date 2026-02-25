package com.example.plantsid  // dopasuj do swojego pakietu

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.jvm.java

class LoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // jeśli ktoś już jest zalogowany, od razu przejdź do MainActivity
        val currentUser = AuthManager.getCurrentUser(this)
        if (currentUser != null) {
            goToMain()
            return
        }

        setContentView(R.layout.activity_login)

        val etEmail: EditText = findViewById(R.id.etEmail)
        val etPassword: EditText = findViewById(R.id.etPassword)
        val btnLogin: Button = findViewById(R.id.btnLogin)
        val btnGoToRegister: Button = findViewById(R.id.btnGoToRegister)
        val tvMessage: TextView = findViewById(R.id.tvLoginMessage)

        btnLogin.setOnClickListener {
            val email = etEmail.text.toString()
            val password = etPassword.text.toString()

            if (AuthManager.login(this, email, password)) {
                tvMessage.text = "Zalogowano jako $email"
                goToMain()
            } else {
                tvMessage.text = "Nieprawidłowy e-mail lub hasło"
            }
        }

        btnGoToRegister.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }
    }

    private fun goToMain() {
        val intent = Intent(this, MainActivity::class.java)
        startActivity(intent)
        finish() // nie wracaj do logowania po Back
    }
}
