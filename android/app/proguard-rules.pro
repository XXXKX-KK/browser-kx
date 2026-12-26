# GeckoView dostarcza własne reguły. SnakeYAML używa klas z JDK, których Android nie ma.
-dontwarn java.beans.**

# Tor jest napisany w C i szuka tych pól i metod po nazwie, a biblioteka nie dostarcza własnych reguł.
-keep class org.torproject.jni.TorService { *; }
