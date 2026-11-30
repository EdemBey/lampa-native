package local.lampanative;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.ViewGroup;
import android.widget.ImageView;

// A picture of a fixed size (cards, the backdrop): a new bitmap in it cannot change its bounds, but ImageView asks for
// a layout of the whole tree whenever the bitmap's own size differs from the last one's (each poster that arrives).
class FixedImage extends ImageView {
    private boolean quiet;

    FixedImage(Context c) {
        super(c);
    }

    @Override
    public void setImageDrawable(Drawable d) {
        ViewGroup.LayoutParams lp = getLayoutParams();
        quiet = lp != null && lp.width != ViewGroup.LayoutParams.WRAP_CONTENT && lp.height != ViewGroup.LayoutParams.WRAP_CONTENT;
        try {
            super.setImageDrawable(d);
        } finally {
            quiet = false;
        }
    }

    @Override
    public void requestLayout() {
        if (!quiet) super.requestLayout();
    }
}
