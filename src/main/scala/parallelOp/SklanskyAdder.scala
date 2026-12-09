package parallelOp

import chisel3._
import _root_.circt.stage.ChiselStage

/**
 * 基于 ParallelOp.prefix 的 Sklansky 并行前缀加法器（任意位宽，进位深度 O(log2(width))）
 *
 * 原理：
 * 1. 按位生成进位产生信号 g_i = a_i & b_i 与进位传播信号 p_i = a_i ^ b_i。
 * 2. 定义满足结合律的进位组并算子：
 *      (gL, pL) ∘ (gR, pR) = (gR || (pR && gL), pR && pL)
 * 3. 调用 ParallelOp.prefix 在 O(log2(width)) 深度内同时得到所有前缀组 (G_i, P_i)。
 * 4. 各位进位 cOut_i = G_i || (P_i && cin)，本位和 sum_i = p_i ^ cIn_i。
 */
class SklanskyAdder(width: Int = 8) extends Module {
  require(width >= 1, "width must be >= 1")

  val io = IO(new Bundle {
    val a    = Input(UInt(width.W))
    val b    = Input(UInt(width.W))
    val cin  = Input(Bool())
    val sum  = Output(UInt(width.W))
    val cout = Output(Bool())
  })

  // 1. 按位产生 (g, p)
  val g = (0 until width).map(i => io.a(i) && io.b(i))
  val p = (0 until width).map(i => io.a(i) ^ io.b(i))

  // 2. Sklansky 并行前缀扫描计算所有位的组进位 (G_i, P_i)
  private def combineGP(left: (Bool, Bool), right: (Bool, Bool)): (Bool, Bool) = {
    val (gL, pL) = left
    val (gR, pR) = right
    (gR || (pR && gL), pR && pL)
  }

  val prefixGP = ParallelOp.prefix(g zip p, combineGP)

  // 3. 计算各位进位输出与最终和
  val carries = prefixGP.map { case (bigG, bigP) => bigG || (bigP && io.cin) }
  val sumBits = (0 until width).map { i =>
    val carryIn = if (i == 0) io.cin else carries(i - 1)
    p(i) ^ carryIn
  }

  io.sum  := VecInit(sumBits).asUInt
  io.cout := carries.last
}

object SklanskyAdder extends App {
  ChiselStage.emitSystemVerilogFile(
    new SklanskyAdder(width = 8),
    args = Array("--target-dir", "gen") ++ args,
    firtoolOpts = Array(
      "-disable-all-randomization",
      "-strip-debug-info",
      "-default-layer-specialization=enable"
    )
  )
}
