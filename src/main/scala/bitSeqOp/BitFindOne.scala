package bitSeqOp

import chisel3._
import chisel3.util._
import _root_.circt.stage.ChiselStage
import parallelOp.ParallelOp

/**
 * 找首 1 工具（从低位 LSB 到高位 MSB，即下标 0 -> width-1 中第一个为 1 的位置）
 *
 * 基于 ParallelOp.prefix 的并行前缀或实现，逻辑深度 O(log2(W))：
 * - oh(in)    ：返回首 1 位置的独热码（全 0 输入返回全 0）
 * - index(in) ：返回首 1 位置的二进制下标（全 0 输入返回 0）
 * - apply(in) ：返回 Valid[UInt]，valid 表示是否存在 1，bits 为首 1 下标
 */
object FindFirstOne {

  private[bitSeqOp] def firstOneBits(bits: Seq[Bool]): Seq[Bool] = {
    require(bits.nonEmpty, "input width must be >= 1")
    val prefixOr = ParallelOp.prefix(bits, (a: Bool, b: Bool) => a || b)
    bits.indices.map { i =>
      if (i == 0) bits(0) else bits(i) && !prefixOr(i - 1)
    }
  }

  /** 返回首 1 位置的独热码（全 0 时输出全 0） */
  def oh(in: UInt): UInt      = VecInit(firstOneBits(in.asBools)).asUInt
  def oh(in: Seq[Bool]): UInt = VecInit(firstOneBits(in)).asUInt

  /** 返回首 1 位置的二进制下标（0 .. width-1，全 0 时返回 0） */
  def index(in: UInt): UInt = {
    val outWidth = math.max(1, log2Ceil(in.getWidth))
    OHToUInt(oh(in)).asTypeOf(UInt(outWidth.W))
  }
  def index(in: Seq[Bool]): UInt = index(VecInit(in).asUInt)

  /** 返回 Valid(下标)：valid 为 true 表示输入非全 0 */
  def apply(in: UInt): Valid[UInt] = {
    val outWidth = math.max(1, log2Ceil(in.getWidth))
    val res      = Wire(Valid(UInt(outWidth.W)))
    res.valid := in.orR
    res.bits  := index(in)
    res
  }
  def apply(in: Seq[Bool]): Valid[UInt] = apply(VecInit(in).asUInt)
}

/**
 * 找尾 1 工具（从高位 MSB 到低位 LSB，即下标 width-1 -> 0 中第一个为 1 的位置 / 最高位 1）
 *
 * 在 Scala 展开期对 Seq[Bool] 做零门延迟反序，复用 FindFirstOne 的并行前缀或，深度 O(log2(W))：
 * - oh(in)    ：返回尾 1 位置的独热码（全 0 输入返回全 0）
 * - index(in) ：返回尾 1 位置的二进制下标（全 0 输入返回 0）
 * - apply(in) ：返回 Valid[UInt]，valid 表示是否存在 1，bits 为尾 1 下标
 */
object FindLastOne {

  /** 返回尾 1 位置的独热码（全 0 时输出全 0） */
  def oh(in: UInt): UInt      = VecInit(FindFirstOne.firstOneBits(in.asBools.reverse).reverse).asUInt
  def oh(in: Seq[Bool]): UInt = VecInit(FindFirstOne.firstOneBits(in.reverse).reverse).asUInt

  /** 返回尾 1 位置的二进制下标（0 .. width-1，全 0 时返回 0） */
  def index(in: UInt): UInt = {
    val outWidth = math.max(1, log2Ceil(in.getWidth))
    OHToUInt(oh(in)).asTypeOf(UInt(outWidth.W))
  }
  def index(in: Seq[Bool]): UInt = index(VecInit(in).asUInt)

  /** 返回 Valid(下标)：valid 为 true 表示输入非全 0 */
  def apply(in: UInt): Valid[UInt] = {
    val outWidth = math.max(1, log2Ceil(in.getWidth))
    val res      = Wire(Valid(UInt(outWidth.W)))
    res.valid := in.orR
    res.bits  := index(in)
    res
  }
  def apply(in: Seq[Bool]): Valid[UInt] = apply(VecInit(in).asUInt)
}

/** 演示模块：同时演示首 1、尾 1、PopCount（1 的个数统计）与 Reverse（位翻转） */
class BitFindOneDemo(width: Int = 8) extends Module {
  require(width >= 1, "width must be >= 1")
  val idxWidth: Int = math.max(1, log2Ceil(width))
  val cntWidth: Int = log2Ceil(width + 1)

  val io = IO(new Bundle {
    val in       = Input(UInt(width.W))
    val first    = Output(Valid(UInt(idxWidth.W)))
    val firstOH  = Output(UInt(width.W))
    val last     = Output(Valid(UInt(idxWidth.W)))
    val lastOH   = Output(UInt(width.W))
    val popCount = Output(UInt(cntWidth.W)) // 统计输入中 1 的个数
    val reversed = Output(UInt(width.W))    // 按位倒序翻转
  })

  val firstOH = FindFirstOne.oh(io.in)
  val lastOH  = FindLastOne.oh(io.in)

  io.firstOH     := firstOH
  io.first.valid := io.in.orR
  io.first.bits  := OHToUInt(firstOH)

  io.lastOH     := lastOH
  io.last.valid := io.in.orR
  io.last.bits  := OHToUInt(lastOH)

  io.popCount := PopCount(io.in)
  io.reversed := Reverse(io.in)
}

object BitFindOneDemo extends App {
  ChiselStage.emitSystemVerilogFile(
    new BitFindOneDemo(width = 8),
    args = Array("--target-dir", "gen") ++ args,
    firtoolOpts = Array(
      "-disable-all-randomization",
      "-strip-debug-info",
      "-default-layer-specialization=enable"
    )
  )
}
