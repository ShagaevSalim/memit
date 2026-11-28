package dev.memit.app;

import android.content.Context;
import android.view.View;
import androidx.appcompat.widget.AppCompatImageView;

/** Square editor frame that fits the entire captured image without cropping it. */
public final class SquarePhotoView extends AppCompatImageView {
    public SquarePhotoView(Context context) { super(context); }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = View.MeasureSpec.getSize(widthMeasureSpec);
        super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY));
    }
}
