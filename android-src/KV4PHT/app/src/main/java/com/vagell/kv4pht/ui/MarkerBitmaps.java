/*
kv4p HT (see http://kv4p.com)
Copyright (C) 2026 Vance Vagell

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

package com.vagell.kv4pht.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import com.vagell.kv4pht.data.ChannelMemory;

/**
 * The markers of the map as images: a shape with a mark, and the name below. Memories differ by shape as well
 * as by colour. The shape is in the middle of the image, which the map centres on the place.
 */
final class MarkerBitmaps {
    private static final float SHAPE_DP = 32;
    private static final float LABEL_SP = 12;
    private static final float LABEL_MAX_DP = 132;
    /** Dark enough for a white mark, at least 5:1, as in the Apple app. */
    private static final int REPEATER = 0xFF0058D0;
    private static final int FREQUENCY = 0xFF1A7F37;
    private static final int BEACON = 0xFFB54A00;
    private static final int CLUSTER = 0xFF303030;
    private static final int OWN = 0xFF0A64D8;

    private MarkerBitmaps() {
    }

    private interface Shape {
        void draw(Canvas canvas, float x, float y, float radius, Paint paint);
    }

    private static final Shape CIRCLE = (canvas, x, y, radius, paint) -> canvas.drawCircle(x, y, radius, paint);
    private static final Shape SQUARE = (canvas, x, y, radius, paint) -> {
        float half = radius * 0.9f;
        canvas.drawRoundRect(x - half, y - half, x + half, y + half, radius / 5, radius / 5, paint);
    };
    private static final Shape DIAMOND = (canvas, x, y, radius, paint) -> {
        Path path = new Path();
        path.moveTo(x, y - radius * 1.15f);
        path.lineTo(x + radius * 1.15f, y);
        path.lineTo(x, y + radius * 1.15f);
        path.lineTo(x - radius * 1.15f, y);
        path.close();
        canvas.drawPath(path, paint);
    };

    static Bitmap memory(Context context, String kind, String mark, String name) {
        if (ChannelMemory.KIND_REPEATER.equals(kind)) {
            return draw(context, CIRCLE, REPEATER, 0xFFFFFFFF, mark, 0xFFFFFFFF, name);
        }
        boolean beacon = ChannelMemory.KIND_BEACON.equals(kind);
        return draw(context, beacon ? DIAMOND : SQUARE, beacon ? BEACON : FREQUENCY, 0xFFFFFFFF, mark,
            0xFFFFFFFF, name);
    }

    static Bitmap station(Context context, String icon, String name) {
        return draw(context, CIRCLE, 0xFFFFFFFF, 0xFF505050, icon, 0xFF000000, name);
    }

    static Bitmap cluster(Context context, int count) {
        return draw(context, CIRCLE, CLUSTER, 0xFFFFFFFF, Integer.toString(count), 0xFFFFFFFF, null);
    }

    static Bitmap own(Context context) {
        return draw(context, CIRCLE, OWN, 0xFFFFFFFF, "", 0xFFFFFFFF, null);
    }

    private static Bitmap draw(Context context, Shape shape, int fill, int edge, String mark, int markColor,
                               String name) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        float density = metrics.density;
        TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LABEL_SP, metrics));
        String label = name == null ? "" : TextUtils.ellipsize(name, text, LABEL_MAX_DP * density,
            TextUtils.TruncateAt.END).toString();
        float labelHeight = label.isEmpty() ? 0 : text.getFontSpacing() + 2 * density;
        float box = SHAPE_DP * density;
        int width = Math.round(Math.max(box, text.measureText(label) + 6 * density));
        // As much room above as the name takes below.
        int height = Math.round(box + 2 * labelHeight);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.setDensity(metrics.densityDpi);
        Canvas canvas = new Canvas(bitmap);
        float x = width / 2f;
        float y = height / 2f;
        float radius = box / 2 - 3 * density;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(fill);
        shape.draw(canvas, x, y, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * density);
        paint.setColor(edge);
        shape.draw(canvas, x, y, radius, paint);

        TextPaint inside = new TextPaint(text);
        inside.setTextSize((mark.length() > 2 ? 10 : 13) * density);
        inside.setColor(markColor);
        canvas.drawText(mark, x, y - (inside.ascent() + inside.descent()) / 2, inside);

        if (!label.isEmpty()) {
            float baseline = y + box / 2 - text.ascent();
            text.setStyle(Paint.Style.STROKE);
            text.setStrokeWidth(3 * density);
            text.setColor(0xFFFFFFFF);
            canvas.drawText(label, x, baseline, text);
            text.setStyle(Paint.Style.FILL);
            text.setColor(0xFF000000);
            canvas.drawText(label, x, baseline, text);
        }
        return bitmap;
    }
}
