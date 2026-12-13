:: content
# Code that moves
```kotlin
fun greet(name: String) {
    println("Hello, $name")
}
```

---

:: content
# Code that moves
```kotlin
fun greet(name: String, greeting: String = "Hello") {
    println("$greeting, $name")
}
```

---

:: content
# Code that moves
```kotlin
class Greeter(private val greeting: String) {
    fun greet(name: String) {
        println("$greeting, $name")
    }
}
```
