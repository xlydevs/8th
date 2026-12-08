# R8 rules for 8th.

# Car App Library: the template host instantiates screens/sessions via
# framework reflection on CarAppService.
-keep class androidx.car.app.** { *; }

# jaudiotagger: crea los cuerpos de los frames ID3 por reflexión y solo usa
# java.awt/javax.imageio/javax.swing fuera de Android (modo Android activado;
# sus herramientas de prueba no entran).
-keep class !org.jaudiotagger.test.**, org.jaudiotagger.** { *; }
-dontwarn java.awt.**
-dontwarn javax.imageio.**
-dontwarn javax.swing.**
