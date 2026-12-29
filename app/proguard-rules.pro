# Keep Hilt and Android entry points intact for release minification
-keepattributes *Annotation*

# Keep Room DAO interfaces intact for reloadable dynamic Proxy wrappers
-keep interface com.sumberbarokah.adminapp.data.local.dao.** { *; }
