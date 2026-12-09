package encoder

import chisel3._
import chisel3.util._

/** 任意位宽树形并行优先编码器（LSB 优先，深度 O(log2(width))） */
class TreePriorityEncoder(width: Int = 8) extends Module {
  require(width >= 1, "width must be >= 1")
  val outWidth = math.max(1, log2Ceil(width))

  val io = IO(new Bundle {
    val in  = Input(UInt(width.W))
    val out = Output(UInt(outWidth.W))
  })

  private def treeReduce(xs: Seq[(Bool, UInt)]): (Bool, UInt) = xs match {
    case Seq(a) => a
    case _ =>
      val (left, right) = xs.splitAt(xs.length / 2)
      val (lValid, lIdx) = treeReduce(left)
      val (rValid, rIdx) = treeReduce(right)
      (lValid || rValid, Mux(lValid, lIdx, rIdx))
  }

  private val entries = (0 until width).map(i => (io.in(i), i.U(outWidth.W)))
  io.out := treeReduce(entries)._2
}

object TreePriorityEncoder extends App {
  VerilogGen.emit(new TreePriorityEncoder(width = 8), args)
}
