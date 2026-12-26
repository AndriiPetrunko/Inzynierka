package com.example.plantsid

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.jvm.java
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.textfield.TextInputLayout
import android.widget.Toast
import android.view.inputmethod.EditorInfo
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

class LoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        val tilEmail: TextInputLayout = findViewById(R.id.tilEmail)
        val tilPassword: TextInputLayout = findViewById(R.id.tilPassword)
        val registerLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->

            if (result.resultCode == RESULT_OK) {

                val registeredEmail = result.data?.getStringExtra(
                    RegisterActivity.EXTRA_EMAIL
                )

                etEmail.setText(registeredEmail)
                etPassword.text.clear()

                tilEmail.error = null
                tilPassword.error = null
                tvMessage.text = ""

                etPassword.requestFocus()

                Toast.makeText(
                    this,
                    "Konto zostało utworzone. Możesz się zalogować.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        etEmail.doAfterTextChanged {
            tilEmail.error = null
            tvMessage.text = ""
        }

        etPassword.doAfterTextChanged {
            tilPassword.error = null
            tvMessage.text = ""
        }

        btnLogin.setOnClickListener {

            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString()

            tilEmail.error = null
            tilPassword.error = null
            tvMessage.text = ""

            if (email.isBlank()) {
                tilEmail.error = "Wprowadź adres e-mail"
                etEmail.requestFocus()
                return@setOnClickListener
            }

            if (password.isBlank()) {
                tilPassword.error = "Wprowadź hasło"
                etPassword.requestFocus()
                return@setOnClickListener
            }

            if (!btnLogin.isEnabled) {
                return@setOnClickListener
            }

            btnLogin.isEnabled = false
            btnGoToRegister.isEnabled = false

            lifecycleScope.launch {

                try {
                    val ok = AuthManager.login(
                        applicationContext,
                        email,
                        password
                    )

                    if (ok) {
                        goToMain()

                    } else if (!AuthManager.isValidEmail(email)) {

                        tilEmail.error = "Niepoprawny format adresu e-mail"
                        etEmail.requestFocus()

                    } else {

                        tvMessage.text =
                            "Nieprawidłowy e-mail lub hasło"
                    }

                } catch (e: CancellationException) {
                    throw e

                } catch (e: Exception) {

                    tvMessage.text =
                        "Wystąpił błąd podczas logowania."

                } finally {
                    btnLogin.isEnabled = true
                    btnGoToRegister.isEnabled = true
                }
            }
        }
        etPassword.setOnEditorActionListener { _, actionId, _ ->

            if (actionId == EditorInfo.IME_ACTION_DONE) {
                btnLogin.performClick()
                true
            } else {
                false
            }
        }

        btnGoToRegister.setOnClickListener {
            registerLauncher.launch(
                Intent(this, RegisterActivity::class.java)
            )
        }
    }

    private fun goToMain() {
        val intent = Intent(this, MainActivity::class.java)
        startActivity(intent)
        finish()
    }
}
