# Keep default optimizations — the format layer uses no reflection.

# pdfbox-android's JPXFilter optionally references gemalto-jp2 for JPEG2000 images, which is not
# bundled; suppress R8 missing-class errors for those optional classes.
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder
