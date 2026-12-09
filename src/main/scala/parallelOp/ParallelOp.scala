package parallelOp

import chisel3._
import chisel3.util._

/**
 * 通用树形并行操作模板（Balanced Binary Tree，逻辑深度 O(log2(N))）
 *
 * 适用于任何满足结合律（Associative）的二元运算：
 * - reduce / apply：将 N 个元素并行归约为 1 个结果（如并行与/或/异或、加法树、最值树、优先选择树）
 * - prefix        ：Sklansky 并行前缀扫描，输出 [x0, op(x0,x1), ..., op(x0..x_{n-1})]
 */
object ParallelOp {

  /** 平衡二叉树并行归约 */
  def apply[T](xs: Seq[T], op: (T, T) => T): T = {
    require(xs.nonEmpty, "ParallelOp requires a non-empty sequence")
    xs match {
      case Seq(a) => a
      case _ =>
        val (left, right) = xs.splitAt(xs.length / 2)
        op(apply(left, op), apply(right, op))
    }
  }

  /** 柯里化写法，便于使用块语法：ParallelOp.reduce(xs) { (a, b) => ... } */
  def reduce[T](xs: Seq[T])(op: (T, T) => T): T = apply(xs, op)

  /** Sklansky 树形并行前缀扫描（深度 O(log2(N))） */
  def prefix[T](xs: Seq[T], op: (T, T) => T): Seq[T] = {
    require(xs.nonEmpty, "ParallelOp.prefix requires a non-empty sequence")
    xs match {
      case Seq(a) => Seq(a)
      case _ =>
        val (left, right) = xs.splitAt(xs.length / 2)
        val lScan = prefix(left, op)
        val rScan = prefix(right, op)
        lScan ++ rScan.map(r => op(lScan.last, r))
    }
  }
}

// =============================================================================
// 基于 ParallelOp 派生的常用硬件并行原语
// =============================================================================

/** 树形并行按位与（支持元素序列或单向量按位 andR） */
object ParallelAND {
  def apply[T <: Data](xs: Seq[T]): T =
    ParallelOp(xs, (a: T, b: T) => (a.asUInt & b.asUInt).asTypeOf(xs.head))
  def apply(bits: Bits): Bool =
    ParallelOp(bits.asBools, (a: Bool, b: Bool) => a && b)
}

/** 树形并行按位或（支持元素序列或单向量按位 orR） */
object ParallelOR {
  def apply[T <: Data](xs: Seq[T]): T =
    ParallelOp(xs, (a: T, b: T) => (a.asUInt | b.asUInt).asTypeOf(xs.head))
  def apply(bits: Bits): Bool =
    ParallelOp(bits.asBools, (a: Bool, b: Bool) => a || b)
}

/** 树形并行按位异或（支持元素序列或单向量按位 xorR） */
object ParallelXOR {
  def apply[T <: Data](xs: Seq[T]): T =
    ParallelOp(xs, (a: T, b: T) => (a.asUInt ^ b.asUInt).asTypeOf(xs.head))
  def apply(bits: Bits): Bool =
    ParallelOp(bits.asBools, (a: Bool, b: Bool) => a ^ b)
}

/** 树形并行加法（截断保持同位宽） */
object ParallelAdd {
  def apply(xs: Seq[UInt]): UInt =
    ParallelOp(xs, (a: UInt, b: UInt) => a + b)
}

/** 树形并行求最大值 / 最小值 */
object ParallelMax {
  def apply(xs: Seq[UInt]): UInt =
    ParallelOp(xs, (a: UInt, b: UInt) => Mux(a >= b, a, b))
}

object ParallelMin {
  def apply(xs: Seq[UInt]): UInt =
    ParallelOp(xs, (a: UInt, b: UInt) => Mux(a <= b, a, b))
}

/** 独热选择并行多路复用器（先按 sel 掩码，再做树形按位或） */
object ParallelMux {
  def apply[T <: Data](in: Seq[(Bool, T)]): T = {
    require(in.nonEmpty, "ParallelMux requires non-empty input")
    val masked = in.map { case (sel, data) => Mux(sel, data.asUInt, 0.U(data.getWidth.W)) }
    ParallelOp(masked, (a: UInt, b: UInt) => a | b).asTypeOf(in.head._2)
  }
  def apply[T <: Data](sel: Seq[Bool], in: Seq[T]): T = apply(sel zip in)
  def apply[T <: Data](sel: Bits, in: Seq[T]): T      = apply(sel.asBools.take(in.length), in)
}

/** 树形并行优先选择器（LSB / 序列前部优先） */
object ParallelPriorityMux {
  def apply[T <: Data](in: Seq[(Bool, T)]): T =
    ParallelOp[(Bool, T)](in, (a, b) => (a._1 || b._1, Mux(a._1, a._2, b._2)))._2
  def apply[T <: Data](sel: Seq[Bool], in: Seq[T]): T = apply(sel zip in)
  def apply[T <: Data](sel: Bits, in: Seq[T]): T      = apply(sel.asBools.take(in.length), in)
}

/** 树形并行优先编码器（输出二进制索引） */
object ParallelPriorityEncoder {
  def apply(in: Seq[Bool]): UInt = {
    require(in.nonEmpty, "ParallelPriorityEncoder requires non-empty input")
    val outWidth = math.max(1, log2Ceil(in.length))
    ParallelPriorityMux(in, in.indices.map(_.U(outWidth.W)))
  }
  def apply(in: Bits): UInt = apply(in.asBools)
}

/** 树形并行优先编码器（输出独热码） */
object ParallelPriorityEncoderOH {
  def apply(in: Seq[Bool]): UInt = {
    require(in.nonEmpty, "ParallelPriorityEncoderOH requires non-empty input")
    ParallelPriorityMux(in, in.indices.map(i => (BigInt(1) << i).U(in.length.W)))
  }
  def apply(in: Bits): UInt = apply(in.asBools)
}

// =============================================================================
// 通用可综合模块模板：直接把任意二元操作包装成独立硬件模块
// =============================================================================

/**
 * 通用并行归约硬件模块模板
 *
 * @param gen          输入/输出元素硬件类型（如 UInt(16.W)）
 * @param n            输入元素个数（>= 1）
 * @param modName      生成的 Verilog 模块名（可选）
 * @param preserveTree 是否用 dontTouch 保留树形中间节点连线（防止 firtool 将结合律加法树拍平）
 * @param op           满足结合律的二元硬件运算
 */
class ParallelReduceModule[T <: Data](
  gen:          => T,
  n:            Int,
  modName:      Option[String] = None,
  preserveTree: Boolean        = false
)(op: (T, T) => T) extends Module {
  require(n >= 1, "n must be >= 1")
  override def desiredName: String = modName.getOrElse(super.desiredName)

  val io = IO(new Bundle {
    val in  = Input(Vec(n, gen))
    val out = Output(gen)
  })

  private def buildTree(xs: Seq[T], isRoot: Boolean): (T, Int) = xs match {
    case Seq(a) => (a, 0)
    case _ =>
      val (left, right) = xs.splitAt(xs.length / 2)
      val (lVal, lDepth) = buildTree(left, isRoot = false)
      val (rVal, rDepth) = buildTree(right, isRoot = false)
      val depth = math.max(lDepth, rDepth) + 1
      val res   = op(lVal, rVal)
      val node = if (preserveTree && !isRoot) {
        val w = WireDefault(res).suggestName(s"tree_lvl$depth")
        dontTouch(w)
      } else {
        res
      }
      (node, depth)
  }

  io.out := (if (preserveTree) buildTree(io.in, isRoot = true)._1 else ParallelOp(io.in, op))
}
