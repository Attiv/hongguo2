package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal fun Hooks.readerFontSummary(): String {
    if (!ReaderFontStore.isEnabled()) return "使用宿主自带字体；开启后可选用本地字体"
    val item = ReaderFontStore.selectedItem()
    return if (item == null) "尚未选择字体，当前仍跟随宿主" else "当前：${item.name}"
}

private fun Hooks.readerFontItemRow(
    act: Activity,
    p: PanelPalette,
    title: String,
    subtitle: String,
    selected: Boolean,
    deletable: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
): LinearLayout {
    val row = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(act, 15f), dp(act, 11f), dp(act, 12f), dp(act, 11f))
        background = roundedBg(act, if (selected) p.accentSoft else p.surfaceAlt, 16f)
        minimumHeight = dp(act, 54f)
    }
    val labels = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_VERTICAL
    }
    labels.addView(TextView(act).apply {
        text = title
        textSize = 15f
        setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
        setTextColor(if (selected) p.accent else p.text)
        includeFontPadding = false
    })
    labels.addView(TextView(act).apply {
        text = subtitle
        textSize = 11.5f
        setTextColor(p.textSecondary)
        includeFontPadding = false
        setPadding(0, dp(act, 3f), 0, 0)
    })
    row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    if (selected) {
        row.addView(TextView(act).apply {
            text = "\u2713"
            textSize = 18f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.accent)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }, LinearLayout.LayoutParams(dp(act, 30f), ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    if (deletable) {
        row.addView(TextView(act).apply {
            text = "删除"
            textSize = 13f
            setTextColor(p.textSecondary)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(dp(act, 8f), dp(act, 6f), dp(act, 4f), dp(act, 6f))
            isClickable = true
            setOnClickListener { onDelete() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    row.setOnClickListener { onSelect() }
    return row
}

internal fun Hooks.showReaderFontEditor(act: Activity, p: PanelPalette, onChanged: (() -> Unit)? = null) {
    try {
        val dialog = SmoothDialog(act)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 18f), dp(act, 18f), dp(act, 18f), dp(act, 16f))
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
        }
        root.addView(TextView(act).apply {
            text = "阅读字体"
            textSize = 20f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.text)
            includeFontPadding = false
        })
        root.addView(TextView(act).apply {
            text = "选用手机本地字体文件（.ttf / .otf），只作用于小说阅读页正文"
            textSize = 11.5f
            setTextColor(p.textSecondary)
            includeFontPadding = false
            setPadding(0, dp(act, 6f), 0, dp(act, 10f))
        })

        val list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 320f)))

        fun rebuild() {
            try {
                list.removeAllViews()
                val items = ReaderFontStore.items()
                val selectedId = ReaderFontStore.selectedId()
                list.addView(
                    readerFontItemRow(
                        act, p, "跟随宿主（默认）", "不使用自定义字体", selectedId.isEmpty(), false,
                        onSelect = {
                            ReaderFontStore.select("")
                            ReaderFontStore.setEnabled(true)
                            ReaderFontHooks.refreshReader(gCurrentActivity)
                            dialog.dismiss()
                            onChanged?.invoke()
                            Toast.makeText(act, "已恢复宿主字体", Toast.LENGTH_SHORT).show()
                        },
                        onDelete = {},
                    ),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = dp(act, 7f)
                    },
                )
                items.forEach { item ->
                    val selected = item.id == selectedId
                    list.addView(
                        readerFontItemRow(
                            act, p, item.name, if (selected) "正在使用" else "本地导入", selected, true,
                            onSelect = {
                                ReaderFontStore.select(item.id)
                                ReaderFontStore.setEnabled(true)
                                ReaderFontHooks.refreshReader(gCurrentActivity)
                                dialog.dismiss()
                                onChanged?.invoke()
                                Toast.makeText(act, "已切换到「${item.name}」", Toast.LENGTH_SHORT).show()
                            },
                            onDelete = {
                                ReaderFontStore.delete(item.id)
                                onChanged?.invoke()
                                rebuild()
                            },
                        ),
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = dp(act, 7f)
                        },
                    )
                }
                if (items.isEmpty()) {
                    list.addView(TextView(act).apply {
                        text = "还没有本地字体，点下方按钮添加"
                        textSize = 12.5f
                        setTextColor(p.textSecondary)
                        includeFontPadding = false
                        setPadding(dp(act, 4f), dp(act, 10f), dp(act, 4f), dp(act, 10f))
                    })
                }
            } catch (e: Throwable) {
                LogUtil.error("阅读字体列表", e)
            }
        }
        rebuild()

        val add = TextView(act).apply {
            text = "＋ 从本地添加字体（.ttf / .otf）"
            textSize = 14f
            gravity = Gravity.CENTER
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = roundedBg(act, p.accent, 18f)
            isClickable = true
            isFocusable = true
            minimumHeight = dp(act, 46f)
            setOnClickListener { ReaderFontHooks.pickFont(act) }
        }
        root.addView(add, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 46f)).apply {
            topMargin = dp(act, 14f)
        })

        ReaderFontHooks.libraryChanged = { rebuild() }
        dialog.setOnDismissListener { ReaderFontHooks.libraryChanged = null }
        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.86f, dimAmount = 0.62f)
        dialog.show()
    } catch (e: Throwable) {
        LogUtil.error("阅读字体编辑", e)
    }
}