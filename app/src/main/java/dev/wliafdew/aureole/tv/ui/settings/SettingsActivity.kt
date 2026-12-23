package dev.wliafdew.aureole.tv.ui.settings

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.wliafdew.aureole.tv.AureoleApp
import dev.wliafdew.aureole.tv.BuildConfig
import dev.wliafdew.aureole.tv.R
import dev.wliafdew.aureole.tv.data.model.LanguageLabels
import dev.wliafdew.aureole.tv.data.model.LanguageOption
import dev.wliafdew.aureole.tv.databinding.ActivitySettingsBinding
import dev.wliafdew.aureole.tv.databinding.ItemChoicePillBinding
import dev.wliafdew.aureole.tv.databinding.ItemQualityCardBinding
import dev.wliafdew.aureole.tv.ui.common.TvUi
import dev.wliafdew.aureole.tv.ui.login.LoginActivity
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private enum class SettingsPane { LANG, VIDEO, ACCOUNT }

    private data class QualityEntry(
        val id: String,
        val title: String,
        val desc: String,
    )

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var audioAdapter: ChoicePillAdapter
    private lateinit var subAdapter: ChoicePillAdapter
    private lateinit var qualityAdapter: QualityCardAdapter

    private var activePane: SettingsPane = SettingsPane.LANG

    private val qualityEntries = listOf(
        QualityEntry("auto", "Tự động", "Tự đo mạng và chọn mức mượt nhất cho TV"),
        QualityEntry("original", "Gốc (Direct Play)", "Phát trực tiếp file gốc khi TV giải mã phần cứng được"),
        QualityEntry("1080p-8m", "1080p Full HD", "8 Mbps · Nét cao, phù hợp TV tầm trung"),
        QualityEntry("720p-4m", "720p HD · Khuyên dùng cho TV yếu", "4 Mbps · Nhẹ CPU/RAM, ít giật lag nhất"),
        QualityEntry("480p-1.2m", "480p Tiết kiệm", "1.2 Mbps · Cho mạng chậm hoặc TV rất yếu"),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = AureoleApp.from(this)
        val userName = app.libraryRepository.currentUser?.name ?: app.sessionStore.userName ?: "Tài khoản"
        binding.sidebarUserName.text = userName
        binding.sidebarAvatar.text = userName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
        binding.accountInfo.text = userName
        binding.serverInfo.text = app.sessionStore.serverUrl
        binding.versionInfo.text = "Aureole TV ${BuildConfig.VERSION_NAME}"

        listOf(binding.backBtn, binding.navLang, binding.navVideo, binding.navAccount, binding.signOutBtn)
            .forEach { TvUi.applyFocusScale(it, scale = 1.03f) }

        binding.backBtn.setOnClickListener { finish() }
        binding.navLang.setOnClickListener { selectPane(SettingsPane.LANG) }
        binding.navVideo.setOnClickListener { selectPane(SettingsPane.VIDEO) }
        binding.navAccount.setOnClickListener { selectPane(SettingsPane.ACCOUNT) }
        binding.signOutBtn.setOnClickListener { performSignOut() }

        setupLists()
        selectPane(SettingsPane.LANG)
        renderValues()
        binding.navLang.requestFocus()
    }

    private fun setupLists() {
        audioAdapter = ChoicePillAdapter(LanguageLabels.audioPreferenceOptions) { option ->
            AureoleApp.from(this).sessionStore.preferredAudioLang = option.code
            renderValues()
            syncLanguagePreferencesToServer()
        }
        binding.audioLangGrid.layoutManager = GridLayoutManager(this, 3)
        binding.audioLangGrid.adapter = audioAdapter
        binding.audioLangGrid.itemAnimator = null

        subAdapter = ChoicePillAdapter(LanguageLabels.subtitlePreferenceOptions) { option ->
            AureoleApp.from(this).sessionStore.preferredSubtitleLang = option.code
            renderValues()
            syncLanguagePreferencesToServer()
        }
        binding.subLangGrid.layoutManager = GridLayoutManager(this, 3)
        binding.subLangGrid.adapter = subAdapter
        binding.subLangGrid.itemAnimator = null

        qualityAdapter = QualityCardAdapter(qualityEntries) { entry ->
            AureoleApp.from(this).sessionStore.qualityPreset = entry.id
            renderValues()
            showFeedback(getString(R.string.settings_saved))
        }
        binding.qualityList.layoutManager = LinearLayoutManager(this)
        binding.qualityList.adapter = qualityAdapter
        binding.qualityList.itemAnimator = null
    }

    private fun selectPane(pane: SettingsPane) {
        activePane = pane
        binding.navLang.isSelected = pane == SettingsPane.LANG
        binding.navVideo.isSelected = pane == SettingsPane.VIDEO
        binding.navAccount.isSelected = pane == SettingsPane.ACCOUNT

        binding.paneLang.visibility = if (pane == SettingsPane.LANG) View.VISIBLE else View.GONE
        binding.paneVideo.visibility = if (pane == SettingsPane.VIDEO) View.VISIBLE else View.GONE
        binding.paneAccount.visibility = if (pane == SettingsPane.ACCOUNT) View.VISIBLE else View.GONE
    }

    private fun renderValues() {
        val store = AureoleApp.from(this).sessionStore
        audioAdapter.setSelectedCode(store.preferredAudioLang)
        subAdapter.setSelectedCode(store.effectiveSubtitleLang)
        qualityAdapter.setSelectedId(store.qualityPreset)
        renderSubtitlePreview(store.effectiveSubtitleLang)
    }

    private fun renderSubtitlePreview(langCode: String?) {
        val sample = when (LanguageLabels.normalizeCode(langCode)) {
            "vi" -> "Chúng ta chỉ có đúng một đêm duy nhất này thôi."
            "en" -> "We only get one shot at this tonight."
            "ja" -> "今夜が唯一のチャンスだ。"
            "ko" -> "오늘 밤이 단 한 번의 기회야."
            "zh" -> "今晚是我们唯一的机会。"
            "" -> null
            else -> "Phụ đề mẫu cho ngôn ngữ đã chọn."
        }
        if (sample != null) {
            binding.subPreviewSample.text = sample
            binding.subPreviewSample.setBackgroundColor(0xA6000000.toInt())
        } else {
            binding.subPreviewSample.text = "Phụ đề đang tắt theo mặc định"
            binding.subPreviewSample.setBackgroundColor(0x00000000)
        }
    }

    private fun syncLanguagePreferencesToServer() {
        val app = AureoleApp.from(this)
        val audio = app.sessionStore.preferredAudioLang
        val sub = app.sessionStore.effectiveSubtitleLang
        lifecycleScope.launch {
            try {
                val updated = app.api.setPreferences(audio, sub)
                app.libraryRepository.updateCachedUser(updated)
                showFeedback(getString(R.string.settings_saved))
            } catch (_: Exception) {
                showFeedback("Đã lưu trên TV (chưa đồng bộ máy chủ)")
            }
        }
    }

    private fun performSignOut() {
        val app = AureoleApp.from(this)
        lifecycleScope.launch {
            app.api.signOut()
            app.sessionStore.clearSession()
            app.libraryRepository.clear()
            startActivity(
                Intent(this@SettingsActivity, LoginActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                },
            )
            finish()
        }
    }

    private fun showFeedback(msg: String) {
        binding.feedbackText.text = msg
        TvUi.fadeIn(binding.feedbackText, 120L)
    }

    private class ChoicePillAdapter(
        private val options: List<LanguageOption>,
        private val onSelect: (LanguageOption) -> Unit,
    ) : RecyclerView.Adapter<ChoicePillAdapter.VH>() {

        private var selectedNorm: String = ""

        fun setSelectedCode(code: String?) {
            selectedNorm = LanguageLabels.normalizeCode(code)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemChoicePillBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            TvUi.applyFocusScale(b.root, scale = 1.035f)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val opt = options[position]
            val active = LanguageLabels.normalizeCode(opt.code) == selectedNorm
            holder.b.pillLabel.text = opt.labelVi
            holder.b.activeDot.visibility = if (active) View.VISIBLE else View.GONE
            holder.b.root.isSelected = active
            holder.b.root.setOnClickListener { onSelect(opt) }
        }

        override fun getItemCount(): Int = options.size
        class VH(val b: ItemChoicePillBinding) : RecyclerView.ViewHolder(b.root)
    }

    private class QualityCardAdapter(
        private val entries: List<QualityEntry>,
        private val onSelect: (QualityEntry) -> Unit,
    ) : RecyclerView.Adapter<QualityCardAdapter.VH>() {

        private var selectedId: String = "auto"

        fun setSelectedId(id: String) {
            selectedId = id
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val b = ItemQualityCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            TvUi.applyFocusScale(b.root, scale = 1.015f)
            return VH(b)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val entry = entries[position]
            val active = entry.id == selectedId
            holder.b.qualityTitle.text = entry.title
            holder.b.qualityDesc.text = entry.desc
            holder.b.qualityCheck.visibility = if (active) View.VISIBLE else View.INVISIBLE
            holder.b.root.isSelected = active
            holder.b.root.setOnClickListener { onSelect(entry) }
        }

        override fun getItemCount(): Int = entries.size
        class VH(val b: ItemQualityCardBinding) : RecyclerView.ViewHolder(b.root)
    }
}
