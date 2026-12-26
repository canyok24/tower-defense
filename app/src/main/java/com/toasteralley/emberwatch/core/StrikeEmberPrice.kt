package com.toasteralley.emberwatch.core

import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow

/**
 * Compact piecewise model of a reference price curve, for Workshop Ember prices that follow a reference curve's shape.
 * Each [Segment] covers levels [Segment.from]..[Segment.to] and stores Chebyshev coefficients of ln(price) against
 * x = (2L - from - to) / (to - from), so evaluating a level is a few dozen floating-point operations and no table of
 * per-level prices is stored. Reusable: Hull Integrity, Core Repair and Emberplate can be given their own segments.
 */
object PiecewiseLogCurve {
    class Segment(val from: Int, val to: Int, val cheb: DoubleArray)

    /** Modelled reference price at [level]; [level] must lie inside one of [segments]. */
    fun reference(segments: List<Segment>, level: Int): Double {
        for (s in segments) {
            if (level >= s.from && level <= s.to) {
                val x = if (s.to > s.from) (2.0 * level - s.from - s.to) / (s.to - s.from) else 0.0
                return exp(chebEval(s.cheb, x))
            }
        }
        throw IllegalArgumentException("level $level is outside the modelled segments")
    }

    /** Clenshaw evaluation of a Chebyshev series. */
    private fun chebEval(c: DoubleArray, x: Double): Double {
        var b1 = 0.0
        var b2 = 0.0
        for (k in c.size - 1 downTo 1) {
            val b0 = 2.0 * x * b1 - b2 + c[k]
            b2 = b1
            b1 = b0
        }
        return x * b1 - b2 + c[0]
    }

    /** Rounds to the nearest whole price (halves up). */
    fun roundPrice(v: Double): Double = floor(v + 0.5)
}

/**
 * Dec 21, 2026: Strike's permanent Workshop Ember price.
 *
 * Up to L73 today's earlier price (the Dec 19 early-game discount on 25 x 1.14^L) is kept, because it is cheaper.
 * From L74 (where the earlier price would pass it) Strike follows the reference Damage price curve one sixth of one
 * percent under it: price(L) = reference(L) x (1 - d(L)), d = 1/600, with two eased user anchors:
 *  - L249 = 1,020,000 exactly; d eases in linearly from 1/600 at L200 to d249 at L249 and back to 1/600 at L300.
 *  - L5,000 = 1,560,000,000 exactly; d starts at d5000 at L5,000 (L4,999 is still 1/600) and eases back to 1/600 at L5,500.
 * The reference curve is modelled by [SEGMENTS] (compact piecewise Chebyshev fits of ln price, worst error under 0.01%),
 * split where the reference curve jumps (L75, 100, 125, 150, 175, 5,000 and every 100 levels from 5,100 to 5,900).
 * The reference curve ends at L5,999 (the end-game anchor). From L6,000 the price continues from the L5,999 price as
 * price(5,999) x (L / 5,999)^TAIL_POWER, a small rise per level (about 0.037% at L6,000) that keeps shrinking, with no
 * jumps, strictly increasing and finite at every Int level.
 * The result never exceeds the earlier price and depends only on the level.
 */
object StrikeEmberPrice {
    /** Dec 26, 2026: last Strike level on the original 25 x 1.14^L price once the early-game discount is gone. */
    const val BRIDGE_FROM_LEVEL = 56
    /** Original Strike price at [BRIDGE_FROM_LEVEL]: floor(25 x 1.14^56) = 38,424. */
    const val BRIDGE_FROM_PRICE = 38_424.0

    /** First level priced from the reference curve; below it the earlier price is kept. */
    const val FIRST_REFERENCE_LEVEL = 74
    /** Last level of the reference curve. */
    const val LAST_REFERENCE_LEVEL = 5_999
    /** Base discount: one sixth of one percent. */
    const val BASE_DISCOUNT = 1.0 / 600.0

    const val ANCHOR_249_LEVEL = 249
    const val ANCHOR_249_PRICE = 1_020_000.0
    const val ANCHOR_249_REFERENCE = 1_059_061.27877065
    const val ANCHOR_5000_LEVEL = 5_000
    const val ANCHOR_5000_PRICE = 1_560_000_000.0
    const val ANCHOR_5000_REFERENCE = 1_737_425_485.08301

    val ANCHOR_249_DISCOUNT = 1.0 - ANCHOR_249_PRICE / ANCHOR_249_REFERENCE
    val ANCHOR_5000_DISCOUNT = 1.0 - ANCHOR_5000_PRICE / ANCHOR_5000_REFERENCE

    /** Tail exponent past L5,999: continues the reference curve's rise of about 0.0373% per level at L5,999. */
    const val TAIL_POWER = 2.2398

    val SEGMENTS: List<PiecewiseLogCurve.Segment> = listOf(
        PiecewiseLogCurve.Segment(74, 74, doubleArrayOf(10.611688821357813)),
        PiecewiseLogCurve.Segment(75, 99, doubleArrayOf(11.004640870378354, 0.3040845354591382, -0.01026659692864656, 0.00046258545777041267, -2.445358901831618e-05)),
        PiecewiseLogCurve.Segment(100, 124, doubleArrayOf(11.641553131720737, 0.23708933337519597, -0.00625038566707134, 0.00021921573586115034, -7.3780808680747695e-06)),
        PiecewiseLogCurve.Segment(125, 149, doubleArrayOf(12.202303772555162, 0.19429010543003578, -0.004200766450744997, 0.00012036455430904277, -3.769281122738204e-06)),
        PiecewiseLogCurve.Segment(150, 174, doubleArrayOf(12.723430455235254, 0.16458001010225695, -0.003016668008617385, 7.345204870703661e-05, -2.3312463393073784e-06)),
        PiecewiseLogCurve.Segment(175, 474, doubleArrayOf(14.334994339195537, 1.0883432204705923, -0.13205126307391848, 0.021335962129375916, -0.003878024029493568, 0.0007362322428139509, -0.00014845769683637154)),
        PiecewiseLogCurve.Segment(475, 774, doubleArrayOf(15.893075834867169, 0.5431431722237181, -0.03290997007395529, 0.002657926148045906, -0.00024145239713930434, 2.3270864673168548e-05, -2.341333361493987e-06)),
        PiecewiseLogCurve.Segment(775, 1074, doubleArrayOf(16.788513524285236, 0.3642225442994897, -0.014801620071420352, 0.0008018849813957199, -4.8863982925233356e-05, 3.163262200671362e-06, -2.1197697184057646e-07)),
        PiecewiseLogCurve.Segment(1075, 1374, doubleArrayOf(17.423824146807515, 0.27429619393819776, -0.008395568311806724, 0.00034257915603664414, -1.5725562025027e-05, 7.660822759873565e-07, -3.913055603952521e-08)),
        PiecewiseLogCurve.Segment(1375, 1674, doubleArrayOf(17.917334925789216, 0.22006598028684116, -0.00540426118211207, 0.00017693086588247664, -6.522017842901198e-06, 2.489385228293799e-07, -1.2239023695523504e-08)),
        PiecewiseLogCurve.Segment(1675, 1974, doubleArrayOf(18.321147810466886, 0.18376850951733384, -0.0037686431305947454, 0.00010303792181046487, -3.171651889947368e-06, 1.0124888320981143e-07, -1.6765104379186983e-09)),
        PiecewiseLogCurve.Segment(1975, 2274, doubleArrayOf(18.662987780018998, 0.1577616846816939, -0.00277750482939792, 6.519668841701053e-05, -1.7192277448785263e-06, 4.550477250983634e-08, 4.707833072508033e-09)),
        PiecewiseLogCurve.Segment(2275, 2574, doubleArrayOf(18.959405644097398, 0.13820907668422885, -0.0021317299894300923, 4.3838517773580144e-05, -1.0176016994272616e-06, 2.4503826669355025e-08, -5.153902081615595e-09)),
        PiecewiseLogCurve.Segment(2575, 2874, doubleArrayOf(19.221086534994754, 0.12297173422674337, -0.0016876051195589222, 3.088171212726121e-05, -6.269985149953914e-07, 1.320939757098231e-08, 1.6801116675873167e-09)),
        PiecewiseLogCurve.Segment(2875, 3174, doubleArrayOf(19.455334382216687, 0.11076227739617077, -0.0013691454838362694, 2.2561239381952574e-05, -4.1877624112957007e-07, 1.0106706840814756e-08, -1.123112713090177e-10)),
        PiecewiseLogCurve.Segment(3175, 3474, doubleArrayOf(19.66736480654796, 0.1007593759269967, -0.0011330238203115686, 1.698540847081603e-05, -2.9329643645711843e-07, 4.702334193784737e-10, -4.662889998738118e-09)),
        PiecewiseLogCurve.Segment(3475, 3774, doubleArrayOf(19.861033067462785, 0.09241419750377138, -0.0009531185606611305, 1.3104350836512735e-05, -1.9624278824717313e-07, 7.790556156825569e-11, 3.223229358353044e-09)),
        PiecewiseLogCurve.Segment(3775, 4074, doubleArrayOf(20.039269832416437, 0.08534606651968261, -0.0008129054224275578, 1.0321546517063253e-05, -1.4491173344022235e-07, 1.7757212078069707e-09, 2.2819958921288125e-09)),
        PiecewiseLogCurve.Segment(4075, 4374, doubleArrayOf(20.204355314377054, 0.07928258521190025, -0.000701505130467526, 8.277943399911236e-06, -1.0797211656040369e-07, 2.534108434138152e-09, 5.228176100074989e-09)),
        PiecewiseLogCurve.Segment(4375, 4674, doubleArrayOf(20.358098626367, 0.07402373445977557, -0.0006115265371043202, 6.732736161849795e-06, -8.54930818841731e-08, -1.4575633067135076e-10, -3.791640427591412e-09)),
        PiecewiseLogCurve.Segment(4675, 4999, doubleArrayOf(20.507664243628053, 0.07503221658313117, -0.0006283072931623485, 7.01220818909063e-06, -8.622312255886293e-08, -1.2247597632936138e-09, -4.2739475033562255e-09)),
        PiecewiseLogCurve.Segment(5000, 5099, doubleArrayOf(21.297680441526804, 0.021956220318783873, -5.380837013962383e-05, 1.7572870720169095e-07)),
        PiecewiseLogCurve.Segment(5100, 5199, doubleArrayOf(22.034751210131713, 0.021529898189276992, -5.1727098556014974e-05, 1.6019508495576326e-07)),
        PiecewiseLogCurve.Segment(5200, 5299, doubleArrayOf(22.77097720687246, 0.02111980286516341, -4.977724097003526e-05, 1.482853218302221e-07)),
        PiecewiseLogCurve.Segment(5300, 5399, doubleArrayOf(23.506390331088124, 0.020725064436455738, -4.793798722301905e-05, 1.5868204114590831e-07)),
        PiecewiseLogCurve.Segment(5400, 5499, doubleArrayOf(24.46416423691269, 0.020344782717863864, -4.6185232176825426e-05, 1.4190354706618585e-07)),
        PiecewiseLogCurve.Segment(5500, 5599, doubleArrayOf(25.4211838438213, 0.01997821627936789, -4.454198493844425e-05, 1.3699803583694112e-07)),
        PiecewiseLogCurve.Segment(5600, 5699, doubleArrayOf(26.377476085555838, 0.019624624464885734, -4.297764510641265e-05, 1.2301541282143874e-07)),
        PiecewiseLogCurve.Segment(5700, 5799, doubleArrayOf(27.333066504827933, 0.01928333308700221, -4.1502250986787435e-05, 1.2420314504902922e-07)),
        PiecewiseLogCurve.Segment(5800, 5899, doubleArrayOf(28.28797929889197, 0.01895370756515066, -4.008995300493592e-05, 1.0748911412979627e-07)),
        PiecewiseLogCurve.Segment(5900, 5999, doubleArrayOf(29.242237423880624, 0.018635145873990098, -3.875093633311925e-05, 1.0871833765880906e-07)),
    )

    /** Discount fraction d(L) applied to the reference price at [level]. */
    fun discount(level: Int): Double {
        val base = BASE_DISCOUNT
        return when {
            level > 200 && level < ANCHOR_249_LEVEL ->
                base + (ANCHOR_249_DISCOUNT - base) * (level - 200) / 49.0
            level == ANCHOR_249_LEVEL -> ANCHOR_249_DISCOUNT
            level > ANCHOR_249_LEVEL && level < 300 ->
                ANCHOR_249_DISCOUNT + (base - ANCHOR_249_DISCOUNT) * (level - ANCHOR_249_LEVEL) / 51.0
            level >= ANCHOR_5000_LEVEL && level < 5_500 ->
                ANCHOR_5000_DISCOUNT + (base - ANCHOR_5000_DISCOUNT) * (level - ANCHOR_5000_LEVEL) / 500.0
            else -> base
        }
    }

    /** Strike's paid Ember price at [level] (price of level -> level + 1). [earlierPrice] is the price before Dec 21, 2026. */
    fun paid(level: Int, earlierPrice: Double): Double {
        val l = level.coerceAtLeast(0)
        if (l < FIRST_REFERENCE_LEVEL) {
            // Dec 26, 2026: Strike no longer gets the Dec 19 early-game discount, so the earlier price is the
            // original 25 x 1.14^L. That passes the L74 curve price (40,539) at L57 (43,804), which would make the
            // price drop from L73 (356,446) to L74. From L57 to L73 the price therefore eases geometrically from
            // the L56 original price (38,424) up to the L74 curve price, so Strike keeps rising every level.
            val join = curve(FIRST_REFERENCE_LEVEL)
            if (earlierPrice > join) {
                val t = (l - BRIDGE_FROM_LEVEL).toDouble() / (FIRST_REFERENCE_LEVEL - BRIDGE_FROM_LEVEL)
                return floor(BRIDGE_FROM_PRICE * (join / BRIDGE_FROM_PRICE).pow(t))
            }
            return earlierPrice
        }
        val p = curve(l)
        return if (p < earlierPrice) p else earlierPrice
    }

    private var endPrice = -1.0

    /** The new curve from L74 on, before the never-above-earlier guard. */
    private fun curve(l: Int): Double {
        if (l == ANCHOR_249_LEVEL) return ANCHOR_249_PRICE
        if (l == ANCHOR_5000_LEVEL) return ANCHOR_5000_PRICE
        if (l <= LAST_REFERENCE_LEVEL) {
            return PiecewiseLogCurve.roundPrice(PiecewiseLogCurve.reference(SEGMENTS, l) * (1.0 - discount(l)))
        }
        var end = endPrice
        if (end < 0.0) {
            end = curve(LAST_REFERENCE_LEVEL)
            endPrice = end
        }
        val tail = end * (l.toDouble() / LAST_REFERENCE_LEVEL).pow(TAIL_POWER)
        return if (tail.isFinite()) PiecewiseLogCurve.roundPrice(tail) else Double.MAX_VALUE
    }
}
