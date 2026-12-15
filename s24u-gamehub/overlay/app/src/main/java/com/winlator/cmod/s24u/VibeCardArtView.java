package com.winlator.cmod.s24u;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;

import java.util.Locale;

/**
 * Custom stylized esports/AAA vector cover artwork renderer for VIBE Console cards.
 * Eliminates generic Android placeholder icons by rendering layered diagonal light slashes,
 * subtle holographic scanlines, a bold stylized game monogram, and optional real game icon.
 */
public class VibeCardArtView extends View {
    private final Paint gradPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint slashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint accentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint scanPaint = new Paint();
    private final Paint monoPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint monoStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final Path slashPath = new Path();
    private final RectF boundsRect = new RectF();
    private final RectF iconRect = new RectF();

    private int startColor = Color.parseColor("#0F172A");
    private int endColor = Color.parseColor("#0E7490");
    private int accentColor = Color.parseColor("#00E5FF");
    private String monogram = "VIBE";
    private Bitmap iconBitmap = null;

    public VibeCardArtView(Context context) {
        super(context);

        slashPaint.setColor(Color.parseColor("#20FFFFFF"));
        scanPaint.setColor(Color.parseColor("#14000000"));
        scanPaint.setStrokeWidth(2f);

        monoPaint.setColor(Color.parseColor("#EBFFFFFF"));
        monoPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        monoPaint.setTextAlign(Paint.Align.CENTER);
        monoPaint.setLetterSpacing(0.14f);

        monoStrokePaint.setStyle(Paint.Style.STROKE);
        monoStrokePaint.setStrokeWidth(3f);
        monoStrokePaint.setColor(Color.parseColor("#44000000"));
        monoStrokePaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        monoStrokePaint.setTextAlign(Paint.Align.CENTER);
        monoStrokePaint.setLetterSpacing(0.14f);

        iconBgPaint.setColor(Color.parseColor("#55000000"));
    }

    public void configure(String title, int startColor, int endColor, int accentColor, Bitmap icon) {
        this.startColor = startColor;
        this.endColor = endColor;
        this.accentColor = accentColor;
        this.iconBitmap = icon;
        this.monogram = computeMonogram(title);
        invalidate();
    }

    private static String computeMonogram(String title) {
        if (title == null) return "VIBE";
        String lower = title.toLowerCase(Locale.ENGLISH);
        if (lower.contains("rdr") || lower.contains("red dead")) return "RDR II";
        if (lower.contains("miles")) return "MILES";
        if (lower.contains("spider")) return "SPIDER-MAN";
        if (lower.contains("gta") || lower.contains("grand theft")) return "GTA V";
        if (lower.contains("cyberpunk")) return "CP 2077";
        if (lower.contains("dx12")) return "DX12 AAA";
        if (lower.contains("dx11")) return "DX11 AAA";
        if (lower.contains("ultra-low") || lower.contains("anti-oom")) return "ANTI-OOM";
        if (lower.contains("1560")) return "2X WIDE";
        if (lower.contains("custom")) return "CUSTOM";
        String clean = title.replaceAll("[^A-Za-z0-9 ]", "").trim();
        if (clean.length() <= 8) return clean.toUpperCase(Locale.ENGLISH);
        return clean.substring(0, 8).toUpperCase(Locale.ENGLISH);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float d = getResources().getDisplayMetrics().density;
        float corner = 14f * d;

        boundsRect.set(0, 0, w, h);
        clipPath.reset();
        clipPath.addRoundRect(boundsRect, new float[]{corner, corner, corner, corner, 0, 0, 0, 0}, Path.Direction.CW);

        int save = canvas.save();
        canvas.clipPath(clipPath);

        // 1. Rich cinematic gradient base
        gradPaint.setShader(new LinearGradient(0, 0, w, h, startColor, endColor, Shader.TileMode.CLAMP));
        canvas.drawRect(boundsRect, gradPaint);

        // 2. Dynamic esports diagonal light slashes
        slashPath.reset();
        slashPath.moveTo(w * 0.56f, 0);
        slashPath.lineTo(w * 0.78f, 0);
        slashPath.lineTo(w * 0.46f, h);
        slashPath.lineTo(w * 0.24f, h);
        slashPath.close();
        canvas.drawPath(slashPath, slashPaint);

        accentPaint.setColor(accentColor);
        accentPaint.setAlpha(75);
        slashPath.reset();
        slashPath.moveTo(w * 0.80f, 0);
        slashPath.lineTo(w * 0.86f, 0);
        slashPath.lineTo(w * 0.54f, h);
        slashPath.lineTo(w * 0.48f, h);
        slashPath.close();
        canvas.drawPath(slashPath, accentPaint);

        // 3. Subtle horizontal scanlines for console texture
        for (float y = 0; y < h; y += 5f * d) {
            canvas.drawLine(0, y, w, y, scanPaint);
        }

        // 4. Bottom vignette fade into card body
        gradPaint.setShader(new LinearGradient(
                0, h * 0.45f, 0, h,
                Color.TRANSPARENT, Color.parseColor("#E00D1424"),
                Shader.TileMode.CLAMP
        ));
        canvas.drawRect(0, h * 0.45f, w, h, gradPaint);

        // 5. Real game icon (if available) or bold esports monogram
        if (iconBitmap != null && !iconBitmap.isRecycled()) {
            float sz = Math.min(w, h) * 0.46f;
            float cx = w * 0.5f;
            float cy = h * 0.54f;
            iconRect.set(cx - sz * 0.56f, cy - sz * 0.56f, cx + sz * 0.56f, cy + sz * 0.56f);
            canvas.drawRoundRect(iconRect, 12f * d, 12f * d, iconBgPaint);
            iconRect.set(cx - sz * 0.5f, cy - sz * 0.5f, cx + sz * 0.5f, cy + sz * 0.5f);
            canvas.drawBitmap(iconBitmap, null, iconRect, null);
        } else {
            float textSize = Math.min(26f * d, w * 0.14f);
            monoPaint.setTextSize(textSize);
            monoStrokePaint.setTextSize(textSize);
            float ty = h * 0.62f;
            canvas.drawText(monogram, w * 0.5f, ty, monoStrokePaint);
            canvas.drawText(monogram, w * 0.5f, ty, monoPaint);
        }

        // 6. Crisp neon bottom accent strip
        accentPaint.setColor(accentColor);
        accentPaint.setAlpha(210);
        canvas.drawRect(0, h - 2.5f * d, w, h, accentPaint);

        canvas.restoreToCount(save);
    }
}
