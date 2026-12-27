# ============================================================
#  WattScore – ProGuard / R8 Regeln
# ============================================================
#
#  WICHTIG: Gson liest und schreibt die Felder von GameSession,
#  UndoStep und HistoryEntry per Reflection. Ohne diese Regeln wuerde R8
#  die Feldnamen umbenennen (score1 -> a, team1Name -> b ...).
#
#  Folge waere: alle bereits gespeicherten Spiele und die
#  komplette Historie der bestehenden Nutzer koennten nach dem
#  Update nicht mehr gelesen werden -> Datenverlust.
#
#  Diese Datei ist also nicht optional, sobald minifyEnabled
#  auf true steht.
# ------------------------------------------------------------

# --- Datenmodelle vollstaendig erhalten (Felder + Namen) ---
-keep class com.watten.app.GameSession { *; }
-keep class com.watten.app.HistoryEntry { *; }
-keep class com.watten.app.UndoStep { *; }

# --- Gson: generische Typen und Annotationen erhalten ---
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes EnclosingMethod
-keepattributes InnerClasses

# TypeToken nutzt anonyme Subklassen, deren generischer Typ
# zur Laufzeit ausgelesen wird.
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

-dontwarn sun.misc.**

# --- Zeilennummern fuer lesbare Crash-Reports in der Play Console ---
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
