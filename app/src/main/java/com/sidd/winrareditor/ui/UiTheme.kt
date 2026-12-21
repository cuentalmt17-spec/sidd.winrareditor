package com.sidd.winrareditor.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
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

    fun crearFondoDialog(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 38f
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

    fun aplicarBlurDialog(context: Context, dialog: AlertDialog) {
        dialog.window?.setDimAmount(0.58f)
        val rootView: View? = (context as? Activity)?.window?.decorView?.rootView
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && rootView != null) {
            dialog.setOnShowListener {
                rootView.setRenderEffect(
                    RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP)
                )
            }
            dialog.setOnDismissListener {
                rootView.setRenderEffect(null)
            }
        }
    }
}
