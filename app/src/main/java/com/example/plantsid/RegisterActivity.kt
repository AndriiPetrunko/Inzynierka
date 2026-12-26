package com.example.plantsid

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import android.graphics.Color
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.textfield.TextInputLayout
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import android.widget.Toast

class RegisterActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_EMAIL = "registered_email"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_register)

        val etEmail: EditText = findViewById(R.id.etEmailReg)
        val etPassword: EditText = findViewById(R.id.etPasswordReg)
        val etPasswordConfirm: EditText = findViewById(R.id.etPasswordRegConfirm)
        val btnRegister: Button = findViewById(R.id.btnRegister)
        val tvMessage: TextView = findViewById(R.id.tvRegisterMessage)
        val tvLengthRule: TextView = findViewById(R.id.tvLengthRule)
        val tvUpperRule: TextView = findViewById(R.id.tvUpperRule)
        val tvLowerRule: TextView = findViewById(R.id.tvLowerRule)
        val tvDigitRule: TextView = findViewById(R.id.tvDigitRule)
        val tvMatchRule: TextView = findViewById(R.id.tvMatchRule)
        val tilPasswordReg: TextInputLayout = findViewById(R.id.tilPasswordReg)
        val tilPasswordConfirm: TextInputLayout = findViewById(R.id.tilPasswordConfirm)
        val tilEmailReg: TextInputLayout = findViewById(R.id.tilEmailReg)
        fun updatePasswordRules() {

            val password = etPassword.text.toString()
            val password2 = etPasswordConfirm.text.toString()

            updateRule(
                tvLengthRule,
                AuthManager.hasMinLength(password),
                "Minimum ${AuthManager.MIN_PASSWORD_LENGTH} znaków"
            )

            updateRule(
                tvUpperRule,
                AuthManager.hasUpperCase(password),
                "Przynajmniej jedna wielka litera"
            )

            updateRule(
                tvLowerRule,
                AuthManager.hasLowerCase(password),
                "Przynajmniej jedna mała litera"
            )

            updateRule(
                tvDigitRule,
                AuthManager.hasDigit(password),
                "Przynajmniej jedna cyfra"
            )

            updateRule(
                tvMatchRule,
                password.isNotBlank() && password == password2,
                "Hasła są identyczne"
            )
        }

        etPassword.doAfterTextChanged {
            tilPasswordReg.error = null
            tilPasswordConfirm.error = null
            updatePasswordRules()
        }

        etPasswordConfirm.doAfterTextChanged {
            tilPasswordConfirm.error = null
            updatePasswordRules()
        }

        updatePasswordRules()
        etEmail.doAfterTextChanged {
            tilEmailReg.error = null
        }

        btnRegister.setOnClickListener {
            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString()
            val password2 = etPasswordConfirm.text.toString()

            tvMessage.text = ""

            if (email.isBlank()) {
                tilEmailReg.error = "Wprowadź adres e-mail"
                etEmail.requestFocus()
                return@setOnClickListener
            }

            if (!AuthManager.isValidEmail(email)) {
                tilEmailReg.error = "Wprowadź poprawny adres e-mail"
                etEmail.requestFocus()
                return@setOnClickListener
            }

            if (password.isBlank()) {
                tilPasswordReg.error = "Wprowadź hasło"
                etPassword.requestFocus()
                return@setOnClickListener
            }

            if (password2.isBlank()) {
                tilPasswordConfirm.error = "Powtórz hasło"
                etPasswordConfirm.requestFocus()
                return@setOnClickListener
            }

            if (!AuthManager.isValidPassword(password)) {
                tilPasswordReg.error = "Hasło nie spełnia wszystkich wymagań"
                etPassword.requestFocus()
                return@setOnClickListener
            }

            if (password != password2) {
                tilPasswordConfirm.error = "Hasła nie są identyczne"
                etPasswordConfirm.requestFocus()
                return@setOnClickListener
            }

            btnRegister.isEnabled = false

            lifecycleScope.launch {

                try {
                    val ok = AuthManager.registerUser(
                        applicationContext,
                        email,
                        password
                    )

                    if (ok) {

                        val resultIntent = Intent()

                        resultIntent.putExtra(EXTRA_EMAIL, email)

                        setResult(RESULT_OK, resultIntent)

                        finish()

                    } else {
                        tilEmailReg.error =
                            "Konto o takim adresie e-mail już istnieje"

                        etEmail.requestFocus()
                    }

                } catch (e: CancellationException) {
                    throw e

                } catch (e: Exception) {

                    Toast.makeText(
                        this@RegisterActivity,
                        "Nie udało się utworzyć konta.",
                        Toast.LENGTH_LONG
                    ).show()

                } finally {
                    btnRegister.isEnabled = true
                }
            }
        }
    }
    private fun updateRule(
        textView: TextView,
        condition: Boolean,
        text: String
    ) {
        if (condition) {
            textView.text = "✓  $text"
            textView.setTextColor(Color.parseColor("#1B5E20"))
        } else {
            textView.text = "○  $text"
            textView.setTextColor(Color.parseColor("#616161"))
        }
    }
}
