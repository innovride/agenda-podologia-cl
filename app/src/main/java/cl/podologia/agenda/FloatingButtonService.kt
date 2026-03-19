package cl.podologia.agenda

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

class FloatingButtonService : Service() {

    private var windowManager: WindowManager? = null
    private var floatingView: View? = null
    private var trashView: ImageView? = null
    private var params: WindowManager.LayoutParams? = null
    private var trashParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        // 1. VISTA DE LA PAPELERA (La "X" para cerrar)
        trashView = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setColorFilter(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.RED)
            }
            setPadding(20, 20, 20, 20)
            visibility = View.GONE // Oculto hasta que se arrastra
        }

        trashParams = WindowManager.LayoutParams(
            150, 150,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = 150 // Margen inferior
        }

        windowManager?.addView(trashView, trashParams)

        // 2. VISTA FLOTANTE (LOGO)
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0; y = 200
        }

        val imageButton = ImageView(this).apply {
            setImageResource(R.drawable.logo_clinica)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setStroke(4, Color.parseColor("#D4AF37"))
                setColor(Color.BLACK)
            }
            setPadding(10, 10, 10, 10)
        }

        val size = (70 * resources.displayMetrics.density).toInt()
        params?.width = size; params?.height = size
        floatingView = imageButton

        windowManager?.addView(floatingView, params)

        // 3. LÓGICA TÁCTIL
        imageButton.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0; private var initialY = 0
            private var initialTouchX = 0f; private var initialTouchY = 0f
            private var isClick = true

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params!!.x; initialY = params!!.y
                        initialTouchX = event.rawX; initialTouchY = event.rawY
                        isClick = true
                        trashView?.visibility = View.VISIBLE // Mostrar X
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        trashView?.visibility = View.GONE

                        // Detectar si soltó en la X
                        val trashCenterX = resources.displayMetrics.widthPixels / 2
                        val trashCenterY = resources.displayMetrics.heightPixels - 150
                        val dist = sqrt((event.rawX - trashCenterX).pow(2) + (event.rawY - trashCenterY).pow(2))

                        if (dist < 200) { // Radio de detección
                            stopSelf()
                            // Matar App
                            val intent = Intent(applicationContext, MainActivity::class.java)
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            intent.putExtra("EXIT", true)
                            startActivity(intent)
                            android.os.Process.killProcess(android.os.Process.myPid())
                            return true
                        }

                        if (isClick && abs(event.rawX - initialTouchX) < 10) {
                            val intent = Intent(this@FloatingButtonService, MainActivity::class.java)
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            startActivity(intent)
                            stopSelf()
                        }
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params!!.x = initialX + (event.rawX - initialTouchX).toInt()
                        params!!.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager?.updateViewLayout(floatingView, params)
                        if (abs(event.rawX - initialTouchX) > 10) isClick = false
                        return true
                    }
                }
                return false
            }
        })
    }

    override fun onDestroy() {
        super.onDestroy()
        if (floatingView != null) windowManager?.removeView(floatingView)
        if (trashView != null) windowManager?.removeView(trashView)
    }
}