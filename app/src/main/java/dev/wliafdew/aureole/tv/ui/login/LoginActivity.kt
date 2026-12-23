package dev.wliafdew.aureole.tv.ui.login

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import dev.wliafdew.aureole.tv.AureoleApp
import dev.wliafdew.aureole.tv.R
import dev.wliafdew.aureole.tv.data.model.UserResponse
import dev.wliafdew.aureole.tv.databinding.ActivityLoginBinding
import dev.wliafdew.aureole.tv.ui.MainActivity
import dev.wliafdew.aureole.tv.ui.common.TvUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private var qrPollJob: Job? = null
    private var codeRequested = false
    private var emailBusy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = AureoleApp.from(this)
        binding.verifyUrlText.text = "${app.sessionStore.serverUrl}/tv"

        listOf(
            binding.retryQrBtn,
            binding.useEmailBtn,
            binding.backToQrBtn,
            binding.primaryAction,
            binding.resendAction,
        ).forEach { TvUi.applyFocusScale(it, scale = 1.04f) }

        setupQrControls()
        setupEmailControls()
        loadShowcaseBackdrop()
        startQrFlow()
        binding.useEmailBtn.requestFocus()
    }

    override fun onDestroy() {
        super.onDestroy()
        qrPollJob?.cancel()
    }

    private fun setupQrControls() {
        binding.retryQrBtn.setOnClickListener { startQrFlow() }
        binding.useEmailBtn.setOnClickListener {
            qrPollJob?.cancel()
            binding.qrContainer.visibility = View.GONE
            binding.emailContainer.visibility = View.VISIBLE
            binding.loginInput.requestFocus()
        }
        binding.backToQrBtn.setOnClickListener {
            binding.emailContainer.visibility = View.GONE
            binding.qrContainer.visibility = View.VISIBLE
            startQrFlow()
            binding.useEmailBtn.requestFocus()
        }
    }

    private fun startQrFlow() {
        qrPollJob?.cancel()
        val app = AureoleApp.from(this)
        val server = app.sessionStore.serverUrl
        binding.verifyUrlText.text = "$server/tv"
        binding.qrLoading.visibility = View.VISIBLE
        binding.qrImage.setImageDrawable(null)
        binding.qrCodeText.text = "---- ----"
        binding.qrCountdownText.text = "Đang tạo mã QR…"
        binding.qrErrorText.visibility = View.GONE
        binding.retryQrBtn.visibility = View.GONE

        qrPollJob = lifecycleScope.launch {
            try {
                val deviceName = buildDeviceName()
                val ticket = app.api.startDeviceLogin(deviceName)
                val fullUrl = app.api.resolveUrl(ticket.verifyPath) ?: "$server/tv?code=${ticket.code}"
                val bitmap = withContext(Dispatchers.Default) {
                    QrCodeGenerator.generate(fullUrl, 360)
                }

                binding.qrLoading.visibility = View.GONE
                binding.qrImage.setImageBitmap(bitmap)
                binding.qrCodeText.text = ticket.code
                binding.verifyUrlText.text = "$server/tv"

                val intervalMs = (ticket.pollIntervalSecs.coerceIn(1L, 5L)) * 1000L
                var remaining = ticket.expiresInSecs

                while (isActive) {
                    binding.qrCountdownText.text = "Chờ xác nhận trên điện thoại · ${formatCountdown(remaining)}"
                    delay(intervalMs)
                    remaining = (remaining - ticket.pollIntervalSecs).coerceAtLeast(0L)

                    val poll = runCatching { app.api.pollDeviceLogin(ticket.deviceId) }.getOrNull() ?: continue
                    when (poll.status) {
                        "approved" -> {
                            val token = poll.token
                            val user = poll.user
                            if (!token.isNullOrBlank() && user != null) {
                                completeSignIn(token, user)
                                return@launch
                            }
                        }
                        "denied" -> {
                            binding.qrErrorText.text = "Yêu cầu đăng nhập đã bị từ chối trên điện thoại."
                            binding.qrErrorText.visibility = View.VISIBLE
                            binding.qrCountdownText.text = "Đang tạo mã QR mới…"
                            delay(2000L)
                            startQrFlow()
                            return@launch
                        }
                        "expired" -> {
                            binding.qrCountdownText.text = "Mã QR đã hết hạn. Đang tạo mã mới…"
                            delay(800L)
                            startQrFlow()
                            return@launch
                        }
                        else -> {
                            poll.expiresInSecs?.let { remaining = it }
                        }
                    }
                }
            } catch (e: Exception) {
                binding.qrLoading.visibility = View.GONE
                binding.qrCountdownText.text = "Không thể tạo mã QR"
                binding.qrErrorText.text = e.message ?: getString(R.string.state_error_generic)
                binding.qrErrorText.visibility = View.VISIBLE
                binding.retryQrBtn.visibility = View.VISIBLE
                binding.retryQrBtn.requestFocus()
            }
        }
    }

    private fun buildDeviceName(): String {
        val brand = Build.BRAND?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        val label = when {
            model.isEmpty() -> "Android TV"
            brand.isNotEmpty() && !model.startsWith(brand, ignoreCase = true) -> "$brand $model"
            else -> model
        }
        return "Aureole TV ($label)"
    }

    private fun formatCountdown(secs: Long): String {
        val m = secs / 60
        val s = secs % 60
        return "%d:%02d".format(m, s)
    }

    // ------------------------------------------------------------------ Fallback Email Sign-In

    private fun setupEmailControls() {
        binding.primaryAction.setOnClickListener {
            if (codeRequested) submitEmailCode() else requestEmailCode()
        }
        binding.resendAction.setOnClickListener { requestEmailCode() }

        binding.loginInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE && !codeRequested) {
                requestEmailCode()
                true
            } else {
                false
            }
        }
        binding.codeInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitEmailCode()
                true
            } else {
                false
            }
        }
    }

    private fun requestEmailCode() {
        if (emailBusy) return
        val login = binding.loginInput.text.toString().trim()
        if (login.isEmpty()) {
            showEmailStatus("Vui lòng nhập tên tài khoản hoặc email.", isError = true)
            binding.loginInput.requestFocus()
            return
        }
        setEmailBusy(true, getString(R.string.login_sending))
        lifecycleScope.launch {
            try {
                AureoleApp.from(this@LoginActivity).api.requestCode(login)
                codeRequested = true
                binding.codeGroup.visibility = View.VISIBLE
                binding.resendAction.visibility = View.VISIBLE
                binding.primaryAction.text = getString(R.string.login_submit)
                showEmailStatus(getString(R.string.login_code_sent), isError = false)
                binding.codeInput.requestFocus()
            } catch (e: Exception) {
                showEmailStatus(e.message ?: getString(R.string.state_error_generic), isError = true)
            } finally {
                setEmailBusy(false)
            }
        }
    }

    private fun submitEmailCode() {
        if (emailBusy) return
        val login = binding.loginInput.text.toString().trim()
        val code = binding.codeInput.text.toString().trim()
        if (code.length < 4) {
            showEmailStatus("Vui lòng nhập đủ mã 6 số từ email.", isError = true)
            binding.codeInput.requestFocus()
            return
        }
        setEmailBusy(true, getString(R.string.login_signing_in))
        lifecycleScope.launch {
            try {
                val app = AureoleApp.from(this@LoginActivity)
                val response = app.api.signIn(login, code)
                val token = response.token
                if (token.isNullOrBlank()) {
                    showEmailStatus("Máy chủ không trả về mã phiên (token).", isError = true)
                    return@launch
                }
                completeSignIn(token, response.user)
            } catch (e: Exception) {
                showEmailStatus(e.message ?: getString(R.string.state_error_generic), isError = true)
            } finally {
                setEmailBusy(false)
            }
        }
    }

    private fun completeSignIn(token: String, user: UserResponse) {
        qrPollJob?.cancel()
        val app = AureoleApp.from(this)
        app.sessionStore.token = token
        app.libraryRepository.updateCachedUser(user)
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            },
        )
        finish()
    }

    private fun setEmailBusy(loading: Boolean, label: String? = null) {
        emailBusy = loading
        binding.primaryAction.isEnabled = !loading
        binding.resendAction.isEnabled = !loading
        if (loading && label != null) {
            binding.primaryAction.text = label
        } else if (!loading) {
            binding.primaryAction.text = getString(if (codeRequested) R.string.login_submit else R.string.login_send_code)
        }
    }

    private fun showEmailStatus(message: String, isError: Boolean) {
        binding.statusText.text = message
        binding.statusText.setTextColor(
            ContextCompat.getColor(this, if (isError) R.color.danger else R.color.glow),
        )
        binding.statusText.visibility = View.VISIBLE
    }

    private fun loadShowcaseBackdrop() {
        val app = AureoleApp.from(this)
        lifecycleScope.launch {
            val first = runCatching { app.api.showcase().firstOrNull() }.getOrNull() ?: return@launch
            TvUi.loadArt(binding.backdropImage, first.backdropUrl, 960, 540)
        }
    }
}
