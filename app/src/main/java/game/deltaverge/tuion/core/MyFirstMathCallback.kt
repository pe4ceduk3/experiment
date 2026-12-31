package game.deltaverge.tuion.core

import game.deltaverge.tuion.rust.MyMathInterface
import game.deltaverge.tuion.rust.getObj

val obj = getObj(MyMath())

class MyMath : MyMathInterface {
    override fun sum(arr: List<Int>): Int {
        var result = 0
        for (i in arr) {
            result += i
        }
        println(result)

        return result
    }
}
