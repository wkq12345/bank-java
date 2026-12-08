terraform {
  required_version = ">= 1.7"
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.0"
    }
  }
}

provider "aws" {
  region = var.region
  default_tags {
    tags = {
      Project     = "bank-java"
      Environment = "portfolio-demo"
    }
  }
}

resource "aws_security_group" "demo" {
  name_prefix = "bank-java-demo-"
  description = "bank-java private demo host with HTTPS egress"
  vpc_id      = var.vpc_id
}

resource "aws_vpc_security_group_egress_rule" "https" {
  security_group_id = aws_security_group.demo.id
  description       = "HTTPS for Session Manager and container images"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
  cidr_ipv4         = "0.0.0.0/0"
}

resource "aws_instance" "demo" {
  ami                         = var.ami_id
  instance_type               = var.instance_type
  subnet_id                   = var.private_subnet_id
  vpc_security_group_ids      = [aws_security_group.demo.id]
  iam_instance_profile        = var.ssm_instance_profile
  associate_public_ip_address = false

  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }

  root_block_device {
    volume_type           = "gp3"
    volume_size           = 40
    encrypted             = true
    delete_on_termination = false
  }

  tags = { Name = "bank-java-demo" }
}

output "instance_id" {
  description = "Instance identifier for authorized Session Manager access."
  value       = aws_instance.demo.id
}
