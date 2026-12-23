package com.sidd.winrareditor.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat

object UiTheme {
    val bgDark = Color.parseColor("#06090F")
    val bgTop = Color.parseColor("#0A111D")
    val glassFill = Color.parseColor("#331E293B")
    val glassInput = Color.parseColor("#4D0F172A")
    val glassStroke = Color.parseColor("#3394A3B8")
    val dialogBg = Color.parseColor("#F5070D18")
    val accentBlue = Color.parseColor("#38BDF8")
    val accentTeal = Color.parseColor("#2DD4BF")
    val textPrimary = Color.parseColor("#F1F5F9")
    val textSecondary = Color.parseColor("#94A3B8")

    private var blurCount = 0

    fun crearFondoDialog(cornerRadius: Float = 28f): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        this.cornerRadius = cornerRadius
        setColor(dialogBg)
        setStroke(2, Color.parseColor("#4D38BDF8"))
    }

    fun crearFondoGlass(radius: Float, strokeColor: Int = glassStroke): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(glassFill)
            setStroke(1, strokeColor)
        }

    fun crearFondoInput(radius: Float): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radius
        setColor(glassInput)
        setStroke(1, Color.parseColor("#2694A3B8"))
    }

    fun crearBotonPrincipal(radius: Float): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(Color.parseColor("#0284C7"), Color.parseColor("#0D9488"))
    ).apply {
        cornerRadius = radius
        setStroke(1, Color.parseColor("#6638BDF8"))
    }

    fun crearCardOpaca(radius: Float, fillHex: String, strokeHex: String): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(Color.parseColor(fillHex))
            setStroke(1, Color.parseColor(strokeHex))
        }

    fun aplicarIcono(
        context: Context,
        view: TextView,
        resId: Int,
        sizeDp: Int = 18,
        paddingDp: Int = 8
    ) {
        val d: Drawable = ContextCompat.getDrawable(context, resId)?.mutate() ?: return
        val density = context.resources.displayMetrics.density
        val sizePx = (sizeDp * density).toInt()
        d.setBounds(0, 0, sizePx, sizePx)
        view.setCompoundDrawables(d, null, null, null)
        view.compoundDrawablePadding = (paddingDp * density).toInt()
    }

    fun aplicarBlurDialog(context: Context, dialog: AlertDialog, onDismissExtra: (() -> Unit)? = null) {
        dialog.window?.setDimAmount(0.58f)
        val rootView: View? = (context as? Activity)?.window?.decorView?.rootView
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && rootView != null) {
            dialog.setOnShowListener {
                blurCount++
                if (blurCount == 1) {
                    rootView.setRenderEffect(
                        RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP)
                    )
                }
            }
            dialog.setOnDismissListener {
                blurCount = (blurCount - 1).coerceAtLeast(0)
                if (blurCount == 0) {
                    rootView.setRenderEffect(null)
                }
                onDismissExtra?.invoke()
            }
        } else if (onDismissExtra != null) {
            dialog.setOnDismissListener { onDismissExtra.invoke() }
        }
    }

    fun limpiarBlurForzado(context: Context) {
        blurCount = 0
        val rootView: View? = (context as? Activity)?.window?.decorView?.rootView
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && rootView != null) {
            rootView.setRenderEffect(null)
        }
    }

    /**
     * Alerta flotante semitransparente con parpadeo suave arriba del cartel activo.
     * tipo: "info", "success", "warn", "delete"
     */
    fun mostrarAlertaFlotante(
        context: Context,
        mensaje: String,
        tipo: String = "info"
    ) {
        val activity = context as? Activity ?: return
        val decor = activity.window?.decorView as? ViewGroup ?: return
        val (strokeHex, textHex) = when (tipo) {
            "success" -> "#802DD4BF" to "#2DD4BF"
            "warn" -> "#80FBBF24" to "#FBBF24"
            "delete" -> "#80F87171" to "#F87171"
            else -> "#8038BDF8" to "#F1F5F9"
        }

        val badge = TextView(context).apply {
            text = mensaje
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(textHex))
            background = crearCardOpaca(16f, "#CC0B1422", strokeHex)
            setPadding(32, 18, 32, 18)
            gravity = Gravity.CENTER
            alpha = 0f
            elevation = 40f
        }

        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            topMargin = (96 * context.resources.displayMetrics.density).toInt()
        }

        decor.addView(badge, lp)
        badge.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                badge.animate().alpha(0.65f).setDuration(260L).withEndAction {
                    badge.animate().alpha(1f).setDuration(260L).withEndAction {
                        badge.animate().alpha(0f).setStartDelay(1050L).setDuration(300L).withEndAction {
                            decor.removeView(badge)
                        }.start()
                    }.start()
                }.start()
            }.start()
    }
}
