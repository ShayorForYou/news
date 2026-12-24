package com.shayor.meridian.ui.kit

import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.ui.unit.dp

/** For lists: rows this far below and above the screen are kept ready. They are made in the idle time between frames, not in the one that shows them. */
val Near = LazyLayoutCacheWindow(520.dp, 360.dp)
