package game.deltaverge.tuion.core

import game.deltaverge.tuion.rust.MyMathInterface

class MyMath : MyMathInterface {
    override fun sum(arr: List<Int>): Int {
        var result = 0
        for (i in arr) {
            result += i
        }
        return result
    }
}
