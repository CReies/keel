# Called by their names from `crates/phone`.
-keep class io.creies.keel.core.local.Native { *; }
-keep class io.creies.keel.core.local.Answer { <init>(...); }
# Only for the proof.
-keep class io.creies.keel.proof.** { *; }
-keep class kotlin.** { *; }
