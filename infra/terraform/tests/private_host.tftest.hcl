mock_provider "aws" {}

variables {
  region               = "ap-southeast-1"
  ami_id               = "ami-0123456789abcdef0"
  private_subnet_id    = "subnet-0123456789abcdef0"
  vpc_id               = "vpc-0123456789abcdef0"
  ssm_instance_profile = "test-managed-instance"
}

run "private_demo_host" {
  command = plan

  assert {
    condition     = aws_instance.demo.associate_public_ip_address == false && aws_instance.demo.metadata_options[0].http_tokens == "required"
    error_message = "The bank-java host must be private and require IMDSv2."
  }

  assert {
    condition     = aws_instance.demo.root_block_device[0].encrypted && aws_instance.demo.root_block_device[0].delete_on_termination == false
    error_message = "bank-java data must use encrypted EBS with retention on termination."
  }
}
