package app.aurora.drive.ui

import android.content.Context
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout

/**
 * Mostra o widget no tamanho "lógico" que ele foi projetado (como num celular) e amplia o resultado
 * para preencher a célula da grade. Assim o conteúdo (texto, ícones) também cresce, em vez de só
 * sobrar espaço em volta. Os toques são convertidos de volta para a escala original.
 */
class ScaledWidgetFrame(context: Context) : FrameLayout(context) {

    var contentScale: Float = 1f
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
                invalidate()
            }
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val childW = (w / contentScale).toInt().coerceAtLeast(1)
        val childH = (h / contentScale).toInt().coerceAtLeast(1)
        for (i in 0 until childCount) {
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(childW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(childH, MeasureSpec.EXACTLY),
            )
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val childW = ((right - left) / contentScale).toInt().coerceAtLeast(1)
        val childH = ((bottom - top) / contentScale).toInt().coerceAtLeast(1)
        for (i in 0 until childCount) {
            getChildAt(i).layout(0, 0, childW, childH)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        canvas.save()
        canvas.scale(contentScale, contentScale)
        super.dispatchDraw(canvas)
        canvas.restore()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val copy = MotionEvent.obtain(ev)
        copy.setLocation(ev.x / contentScale, ev.y / contentScale)
        val handled = super.dispatchTouchEvent(copy)
        copy.recycle()
        return handled
    }

    /** Adiciona a view do widget ocupando todo o espaço lógico. */
    fun setContent(view: View) {
        removeAllViews()
        addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}
