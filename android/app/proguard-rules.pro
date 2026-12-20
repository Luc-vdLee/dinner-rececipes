# kotlinx.serialization keeps its generated serializers through its own consumer rules.
# Firestore maps grocery documents by hand (no reflection), so nothing else is needed.
-keepattributes *Annotation*, InnerClasses
