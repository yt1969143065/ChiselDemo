package encoder

import chisel3._
import chisel3.util._

/** 任意位宽优先编码器（LSB 优先，width 位输入 → log2Ceil(width) 位二进制输出） */
class PriorityBinEncoder(width: Int = 8) extends Module {
  require(width >= 1, "width must be >= 1")
  val outWidth = math.max(1, log2Ceil(width))

  val io = IO(new Bundle {
    val in  = Input(UInt(width.W))
    val out = Output(UInt(outWidth.W))
  })
  io.out := PriorityEncoder(io.in)
}

object PriorityBinEncoder extends App {
  VerilogGen.emit(new PriorityBinEncoder(width = 8), args)
}
