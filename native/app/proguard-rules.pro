# مكتبة قراءة العلبة (ML Kit) تنشئ هذي الأصناف باسمها وقت التشغيل. قاعدة المكتبة تبقي الصنف بس،
# وR8 يشيل دالة البناء الفاضية، فالقراءة كانت تفشل دايمًا في النسخة المصغّرة (23 ديسمبر، من جوال عماد).
# native/tests/dex_check.sh يتأكد إنها باقية.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
